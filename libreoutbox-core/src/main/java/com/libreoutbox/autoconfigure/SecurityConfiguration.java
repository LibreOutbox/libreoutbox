// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.autoconfigure;

import com.libreoutbox.apikeys.security.ApiKeyAuthenticationFilter;
import com.libreoutbox.apikeys.service.ApiKeyService;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.config.NodeRole;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.error.ErrorResponses;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.common.web.ApiPaths;
import com.libreoutbox.common.web.ConcurrencyLimitFilter;
import com.libreoutbox.common.web.FixedWindowRateLimiter;
import com.libreoutbox.common.web.RequestSizeFilter;
import com.libreoutbox.identity.security.ExternalIdentityFilter;
import com.libreoutbox.identity.security.SessionAuthenticationFilter;
import com.libreoutbox.identity.service.ExternalIdentityService;
import com.libreoutbox.identity.service.SessionService;
import com.libreoutbox.mcp.config.McpProperties;
import com.libreoutbox.mcp.config.McpResource;
import com.libreoutbox.mcp.engine.McpToolCatalog;
import com.libreoutbox.mcp.security.McpAuthenticationFilter;
import com.libreoutbox.mcp.security.McpRequestFilter;
import com.libreoutbox.spi.identity.ExternalIdentityResolver;
import com.libreoutbox.spi.oauth.AccessTokenResolver;
import com.libreoutbox.workspaces.security.WorkspaceContextFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderNotFoundException;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * The LibreOutbox HTTP security chain.
 *
 * <ul>
 *   <li>Stateless: no HTTP session and no session management filter; browser sessions are
 *       LibreOutbox's own revocable tokens, and the security context lives only in the request.
 *   <li>Authentication order: API key bearer, OAuth access token, external identity resolvers,
 *       session cookie; the MCP endpoint accepts only OAuth access tokens (the other filters skip
 *       it). Then the workspace is selected from {@code X-Workspace-Id}, and MCP rate limits and
 *       scope challenges apply.
 *   <li>CSRF: double-submit cookie ({@code XSRF-TOKEN} echoed in {@code X-XSRF-TOKEN}) for every
 *       unsafe request that carries ambient credentials (see {@link #csrfRequired(boolean)}).
 *       Bearer requests are not ambient credentials, so a cross-site page cannot forge them.
 *       Unsubscribe and tracking endpoints are exempt because mail clients call them without
 *       cookies (RFC 8058 one-click unsubscribe). The token is stable for the whole session, so
 *       concurrent requests never race on it; it is issued when missing and replaced only when a
 *       session starts or ends ({@code SessionCookies}).
 *   <li>Deny by default: anything not listed is denied; every API operation also states its
 *       permission with {@code @PreAuthorize}.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {
    /** Unauthenticated API endpoints; each also declares {@code @PreAuthorize("permitAll()")}. */
    static final String[] PUBLIC_API_PATHS = {
        "/api/v1/setup/**",
        "/api/v1/auth/login",
        "/api/v1/auth/signup",
        "/api/v1/auth/logout",
        "/api/v1/auth/csrf",
        "/api/v1/invitations/register",
        "/api/v1/invitations/lookup",
        "/api/u/**",
        "/api/t/**",
        "/api/v1/provider-feedback/**"
    };

    /** The embedded OAuth authorization server's endpoints, below the MCP area; public. */
    static final String[] OAUTH_PATHS = {
        "/mcp/oauth/authorize", "/mcp/oauth/token", "/mcp/oauth/revoke"
    };

    /**
     * OAuth discovery documents (RFC 8414, RFC 9728) and the OpenAI apps domain verification token,
     * below the MCP area and at the root; public by definition.
     */
    static final String[] WELL_KNOWN_PATHS = {
        "/mcp/.well-known/oauth-authorization-server",
        "/mcp/.well-known/oauth-protected-resource",
        "/mcp/.well-known/openai-apps-challenge",
        "/.well-known/oauth-authorization-server",
        "/.well-known/oauth-authorization-server/mcp",
        "/.well-known/oauth-protected-resource",
        "/.well-known/oauth-protected-resource/mcp",
        "/.well-known/openai-apps-challenge"
    };

    /**
     * OAuth endpoints called by clients without cookies, and the MCP endpoint, which ignores
     * cookies (only bearer credentials), so none of them needs a CSRF token.
     */
    private static final String[] NON_COOKIE_PATHS = {
        "/mcp/oauth/token", "/mcp/oauth/revoke", ApiPaths.MCP
    };

    /** Called by MCP clients from browsers (inspectors): any origin, never with credentials. */
    private static final String[] OAUTH_CORS_PATHS = {
        "/.well-known/**", "/mcp/.well-known/**", "/mcp/oauth/token", "/mcp/oauth/revoke"
    };

    /**
     * Operational endpoints for the internal network: health and info for probes, metrics for
     * monitoring, the OpenAPI document and Swagger UI. A reverse proxy exposes only {@code
     * /api/**}, {@code /mcp}, {@code /mcp/**} and {@code /.well-known/**}, so these are never
     * reachable from the internet in the documented deployment; operators who publish the container
     * port directly can move them to a separate port with {@code management.server.port}.
     */
    static final String[] INTERNAL_PATHS = {"/internal/**", "/error"};

    /**
     * Mail clients and email providers call these without cookies (RFC 8058 one-click unsubscribe,
     * link tracking, provider feedback webhooks).
     */
    private static final String[] MAIL_CLIENT_PATHS = {
        "/api/u/**", "/api/t/**", "/api/v1/provider-feedback/**"
    };

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

    /** Public endpoints that start or join a session: CSRF applies even without credentials. */
    private static final Set<String> LOGIN_CSRF_PATHS =
            Set.of(
                    "/api/v1/setup",
                    "/api/v1/auth/login",
                    "/api/v1/auth/signup",
                    "/api/v1/auth/logout",
                    "/api/v1/invitations/register",
                    "/api/v1/invitations/lookup");

    private static final String SETUP_PATH = "/api/v1/setup/";

    private static final String CONTENT_SECURITY_POLICY =
            "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; "
                    + "object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'";

    @Bean
    @Order(SecurityFilterChainOrder.VALUE)
    SecurityFilterChain libreOutboxSecurityFilterChain(
            HttpSecurity http,
            LibreOutboxProperties properties,
            CsrfTokenRepository csrfTokens,
            ApiKeyService apiKeys,
            SessionService sessions,
            ExternalIdentityService externalIdentities,
            ObjectProvider<ExternalIdentityResolver> resolvers,
            WorkspaceRoleLookup roles,
            ErrorResponses errors,
            ObjectProvider<AccessTokenResolver> accessTokens,
            ObjectProvider<McpToolCatalog> mcpTools,
            McpResource mcpResource,
            McpProperties mcp,
            Clock clock)
            throws Exception {
        http.securityMatcher(properties.security().pathPatterns().toArray(String[]::new))
                .csrf(csrf ->
                        csrf.csrfTokenRepository(csrfTokens)
                                .csrfTokenRequestHandler(plainCsrfHandler())
                                .requireCsrfProtectionMatcher(
                                        csrfRequired(
                                                resolvers.orderedStream().findAny().isPresent()))
                                .ignoringRequestMatchers(MAIL_CLIENT_PATHS)
                                .ignoringRequestMatchers(NON_COOKIE_PATHS))
                .cors(cors -> cors.configurationSource(corsConfiguration(properties, mcp)))
                .securityContext(context ->
                        context.securityContextRepository(
                                new RequestAttributeSecurityContextRepository()))
                // Session management would treat every request authenticated by our filters as a
                // new sign-in and run its strategies (including CSRF token rotation) each time.
                .sessionManagement(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .headers(headers ->
                        headers.contentSecurityPolicy(
                                        csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                                .referrerPolicy(referrer ->
                                        referrer.policy(
                                                ReferrerPolicyHeaderWriter.ReferrerPolicy
                                                        .NO_REFERRER))
                                .frameOptions(Customizer.withDefaults()))
                .exceptionHandling(handling ->
                        handling.authenticationEntryPoint(
                                        (request, response, exception) -> {
                                            if (ApiPaths.isMcp(request)) {
                                                response.setHeader(
                                                        HttpHeaders.WWW_AUTHENTICATE,
                                                        mcpResource.unauthorizedChallenge(false));
                                            }

                                            errors.write(
                                                    request, response, ErrorCode.UNAUTHENTICATED);
                                        })
                                .accessDeniedHandler((request, response, exception) ->
                                        errors.write(
                                                request, response, accessDeniedCode(exception))))
                .authorizeHttpRequests(requests ->
                        requests.requestMatchers(PUBLIC_API_PATHS)
                                .permitAll()
                                .requestMatchers(OAUTH_PATHS)
                                .permitAll()
                                .requestMatchers(INTERNAL_PATHS)
                                .permitAll()
                                .requestMatchers(WELL_KNOWN_PATHS)
                                .permitAll()
                                .requestMatchers(ApiPaths.MCP, ApiPaths.MCP + "/**")
                                .access(mcpAccess())
                                .requestMatchers("/api/**")
                                .access(apiAccess(properties))
                                .anyRequest()
                                .denyAll())
                .addFilterBefore(
                        new ConcurrencyLimitFilter(
                                properties.security().maxConcurrentRequests(),
                                properties.security().concurrencyWait(),
                                errors),
                        CsrfFilter.class)
                .addFilterBefore(
                        new RequestSizeFilter(properties.security().maxRequestBytes(), errors),
                        CsrfFilter.class)
                .addFilterBefore(
                        new ApiKeyAuthenticationFilter(apiKeys, errors),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(
                        new McpAuthenticationFilter(
                                accessTokens::getIfAvailable, mcpResource, errors),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(
                        new ExternalIdentityFilter(
                                resolvers.orderedStream().toList(), externalIdentities),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(
                        new SessionAuthenticationFilter(sessions),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(
                        new WorkspaceContextFilter(roles, errors),
                        AnonymousAuthenticationFilter.class)
                .addFilterBefore(
                        new McpRequestFilter(
                                new FixedWindowRateLimiter(
                                        mcp.requestsPerMinute(),
                                        Duration.ofMinutes(1),
                                        MCP_RATE_LIMIT_KEYS,
                                        clock),
                                () -> toolPermissions(mcpTools),
                                roles,
                                mcpResource,
                                errors,
                                properties.security().maxRequestBytes()),
                        AnonymousAuthenticationFilter.class);

        return http.build();
    }

    /**
     * Prevents Spring Boot from creating a default in-memory user with a generated password;
     * LibreOutbox authenticates through its own filters only.
     */
    @Bean
    @ConditionalOnMissingBean
    AuthenticationManager libreOutboxAuthenticationManager() {
        return authentication -> {
            throw new ProviderNotFoundException("LibreOutbox authenticates with its own filters");
        };
    }

    /**
     * The XSRF-TOKEN cookie: readable by the dashboard's JavaScript, Secure and SameSite like the
     * session.
     */
    @Bean
    @ConditionalOnMissingBean
    CsrfTokenRepository libreOutboxCsrfTokenRepository(LibreOutboxProperties properties) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        String domain = properties.security().cookieDomain();
        repository.setCookieCustomizer(cookie -> {
            cookie.secure(properties.identity().secureCookies()).sameSite("Lax").path("/");

            if (domain != null && !domain.isBlank()) {
                cookie.domain(domain);
            }
        });

        return repository;
    }

    /** Non-masked tokens: the header must equal the cookie, which single-page clients can read. */
    private static CsrfTokenRequestAttributeHandler plainCsrfHandler() {
        CsrfTokenRequestAttributeHandler handler = new CsrfTokenRequestAttributeHandler();
        handler.setCsrfRequestAttributeName(null);

        return handler;
    }

    /**
     * API paths need authentication on API nodes. Nodes without the {@code api} role register no
     * controllers, so every API path answers 404 there instead of asking for credentials.
     */
    static AuthorizationManager<RequestAuthorizationContext> apiAccess(
            LibreOutboxProperties properties) {
        return properties.hasRole(NodeRole.API)
                ? AuthenticatedAuthorizationManager.authenticated()
                : (authentication, context) -> new AuthorizationDecision(true);
    }

    /**
     * The MCP endpoint admits only OAuth clients holding a token issued for it; API keys, sessions
     * and external identities never reach a tool, even if a filter authenticated them.
     */
    static AuthorizationManager<RequestAuthorizationContext> mcpAccess() {
        return (authentication, context) ->
                new AuthorizationDecision(
                        McpAuthenticationFilter.isOAuthClient(authentication.get()));
    }

    /** Missing or wrong CSRF tokens get their own code, so clients know to refresh the token. */
    static ErrorCode accessDeniedCode(AccessDeniedException exception) {
        return exception instanceof CsrfException
                ? ErrorCode.CSRF_TOKEN_INVALID
                : ErrorCode.FORBIDDEN;
    }

    /**
     * Whether an unsafe request needs a CSRF token. CSRF protects ambient credentials, which the
     * browser attaches on its own; a request that carries none cannot be forged into acting as
     * anyone, so it skips the check and gets a plain 401 from authentication instead of a
     * misleading CSRF error (API clients that forgot their key). The token stays required for:
     *
     * <ul>
     *   <li>any request with a cookie (the session cookie, or a cookie a proxy turns into an
     *       identity) or a non-bearer {@code Authorization} header (for example HTTP basic
     *       authentication added by a browser or a proxy), since those are ambient;
     *   <li>the public sign-in, sign-up, setup and invitation endpoints (login CSRF protection),
     *       which need no existing credential;
     *   <li>every request when external identity resolvers are installed: they may read any header
     *       (one a reverse proxy adds from its own cookie, a client certificate), so a request
     *       without cookies may still be authenticated ambiently, and it is treated like a session.
     * </ul>
     */
    static RequestMatcher csrfRequired(boolean externalIdentities) {
        return request ->
                !SAFE_METHODS.contains(request.getMethod())
                        && !hasBearer(request)
                        && (externalIdentities
                                || hasAmbientCredentials(request)
                                || isLoginCsrfPath(request));
    }

    private static boolean hasAmbientCredentials(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.COOKIE) != null
                || request.getHeader(HttpHeaders.AUTHORIZATION) != null;
    }

    private static boolean isLoginCsrfPath(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());

        return LOGIN_CSRF_PATHS.contains(path) || path.startsWith(SETUP_PATH);
    }

    private static boolean hasBearer(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);

        return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7);
    }

    private static Map<String, Set<Permission>> toolPermissions(
            ObjectProvider<McpToolCatalog> catalog) {
        McpToolCatalog tools = catalog.getIfAvailable();

        return tools == null ? Map.of() : tools.permissions();
    }

    /**
     * CORS: the OAuth discovery, token and revocation endpoints accept any origin without
     * credentials (browser-based MCP clients); the MCP endpoint accepts the configured {@code
     * libreoutbox.mcp.allowed-origins}; the rest of the API the dashboard origins, with
     * credentials. More specific patterns are registered first because the first match wins.
     */
    private static CorsConfigurationSource corsConfiguration(
            LibreOutboxProperties properties, McpProperties mcp) {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        CorsConfiguration oauth = new CorsConfiguration();
        oauth.addAllowedOriginPattern("*");
        oauth.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        oauth.setAllowedHeaders(List.of("Content-Type", "Authorization", "MCP-Protocol-Version"));
        oauth.setAllowCredentials(false);
        oauth.setMaxAge(3600L);

        for (String path : OAUTH_CORS_PATHS) {
            source.registerCorsConfiguration(path, oauth);
        }

        if (!mcp.allowedOrigins().isEmpty()) {
            CorsConfiguration mcpCors = new CorsConfiguration();
            mcpCors.setAllowedOrigins(mcp.allowedOrigins());
            mcpCors.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
            mcpCors.setAllowedHeaders(
                    List.of(
                            "Content-Type",
                            "Authorization",
                            "Accept",
                            "Mcp-Session-Id",
                            "MCP-Protocol-Version",
                            "Last-Event-ID"));
            mcpCors.setExposedHeaders(List.of("WWW-Authenticate", "Mcp-Session-Id"));
            mcpCors.setAllowCredentials(false);
            mcpCors.setMaxAge(3600L);
            source.registerCorsConfiguration(ApiPaths.MCP, mcpCors);
        }

        List<String> origins = properties.security().allowedOrigins();

        if (origins.isEmpty()) {
            return source;
        }

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(
                List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(
                List.of(
                        "Content-Type",
                        "Authorization",
                        "X-XSRF-TOKEN",
                        WorkspaceContextFilter.HEADER));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        source.registerCorsConfiguration("/api/**", configuration);

        return source;
    }

    /** Distinct credentials and addresses tracked per minute by the MCP rate limit. */
    private static final int MCP_RATE_LIMIT_KEYS = 100_000;

    /** Order of the LibreOutbox chain: before Spring Boot's default chain. */
    static final class SecurityFilterChainOrder {
        static final int VALUE = 10;

        private SecurityFilterChainOrder() {}
    }
}
