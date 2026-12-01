// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.oauth.service;

import com.libreoutbox.audit.service.AuditService;
import com.libreoutbox.common.crypto.Hashes;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.security.Permission;
import com.libreoutbox.common.security.Role;
import com.libreoutbox.common.security.WorkspaceRoleLookup;
import com.libreoutbox.oauth.api.dto.AuthorizationDecisionRequest;
import com.libreoutbox.oauth.api.dto.AuthorizationRequestResponse;
import com.libreoutbox.oauth.api.dto.ConsentExistingConnectionResponse;
import com.libreoutbox.oauth.api.dto.ConsentWorkspaceResponse;
import com.libreoutbox.oauth.config.OAuthEndpoints;
import com.libreoutbox.oauth.config.OAuthProperties;
import com.libreoutbox.oauth.engine.OAuthTokens;
import com.libreoutbox.oauth.engine.Pkce;
import com.libreoutbox.oauth.engine.QueryUris;
import com.libreoutbox.oauth.entity.OAuthAuthorizationRequest;
import com.libreoutbox.oauth.entity.OAuthClient;
import com.libreoutbox.oauth.entity.OAuthGrant;
import com.libreoutbox.oauth.mapper.OAuthMapper;
import com.libreoutbox.oauth.model.AuthorizationRequestStatus;
import com.libreoutbox.oauth.model.AuthorizeParameters;
import com.libreoutbox.oauth.model.OAuthError;
import com.libreoutbox.oauth.model.OAuthException;
import com.libreoutbox.oauth.model.OAuthScopes;
import com.libreoutbox.oauth.model.WorkspaceIdList;
import com.libreoutbox.oauth.repository.OAuthAuthorizationRequestRepository;
import com.libreoutbox.oauth.validation.RedirectUriPolicy;
import com.libreoutbox.workspaces.api.dto.WorkspaceSummaryResponse;
import com.libreoutbox.workspaces.service.WorkspaceService;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The authorization endpoint and the consent decision. The authorization endpoint validates the
 * request, stores it and sends the browser to the dashboard, which signs the user in, shows the
 * consent screen (client, redirect host, workspaces and scopes) and posts the decision; the
 * decision answers with the client's redirect URI carrying the code, the state and the issuer (RFC
 * 9207).
 *
 * <p>Errors are only redirected to the client once its redirect URI is known to be registered;
 * otherwise the browser goes to the dashboard's consent page with an {@code error} parameter, so
 * the endpoint never redirects to an unregistered URI.
 *
 * <p>The consent screen and the decision resolve the client (which may fetch its metadata document)
 * before and outside their database transaction; no transaction is held across a network call.
 */
@Service
public class AuthorizationService {
    static final int MAX_STATE_LENGTH = 1000;

    private final OAuthAuthorizationRequestRepository requests;
    private final OAuthClientService clients;
    private final WorkspaceService workspaces;
    private final WorkspaceRoleLookup roles;
    private final GrantService grants;
    private final AuditService audit;
    private final OAuthEndpoints endpoints;
    private final OAuthProperties properties;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public AuthorizationService(
            OAuthAuthorizationRequestRepository requests,
            OAuthClientService clients,
            WorkspaceService workspaces,
            WorkspaceRoleLookup roles,
            GrantService grants,
            AuditService audit,
            OAuthEndpoints endpoints,
            OAuthProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.requests = requests;
        this.clients = clients;
        this.workspaces = workspaces;
        this.roles = roles;
        this.grants = grants;
        this.audit = audit;
        this.endpoints = endpoints;
        this.properties = properties;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Handles an authorization request; returns where to redirect the browser. */
    @Transactional
    public String authorize(AuthorizeParameters parameters) {
        if (isBlank(parameters.clientId())) {
            return consentError(OAuthError.INVALID_REQUEST);
        }

        Optional<OAuthClient> client = clients.find(parameters.clientId());

        if (client.isEmpty() && !clients.isMetadataDocumentClient(parameters.clientId())) {
            return consentError(OAuthError.INVALID_CLIENT);
        }

        Optional<String> redirectUri = redirectUri(client, parameters.redirectUri());

        if (redirectUri.isEmpty()) {
            return consentError(OAuthError.INVALID_REDIRECT_URI);
        }

        try {
            return consentPage(store(parameters, redirectUri.get()));
        } catch (OAuthException exception) {
            return client.isPresent()
                    ? clientError(redirectUri.get(), parameters.state(), exception)
                    : consentError(exception.error());
        }
    }

    /**
     * The consent screen data of a pending request, for the signed-in user. Runs without a
     * transaction of its own: the client is resolved first, then each read uses a short one.
     */
    public AuthorizationRequestResponse details(String handle, UUID userId) {
        OAuthAuthorizationRequest request = pending(requests.findByHandleHash(hash(handle)));
        OAuthClient client = clientForConsent(request, userId);

        return consentScreen(request, client, userId);
    }

    /**
     * Records the user's decision; returns the client redirect URI to send the browser to. The
     * client is resolved first; the decision then runs in a short transaction that locks the
     * request and checks again that it is pending.
     */
    public String decide(String handle, UUID userId, AuthorizationDecisionRequest decision) {
        OAuthAuthorizationRequest peeked = pending(requests.findByHandleHash(hash(handle)));
        OAuthClient client = clientForConsent(peeked, userId);

        return transaction.execute(status -> {
            OAuthAuthorizationRequest request =
                    pending(requests.findLockedByHandleHash(hash(handle)));

            return applyDecision(request, client, userId, decision);
        });
    }

    private AuthorizationRequestResponse consentScreen(
            OAuthAuthorizationRequest request, OAuthClient client, UUID userId) {
        Set<Permission> requested = OAuthScopes.parse(request.getRequestedScopes());
        List<WorkspaceSummaryResponse> memberships = workspaces.listForUser(userId);
        Optional<OAuthGrant> existing = grants.activeGrantOf(userId, client.getId());
        Set<UUID> granted = existing.map(g -> grants.workspaceIdsOf(g.getId())).orElse(Set.of());

        return new AuthorizationRequestResponse(
                OAuthMapper.toSummary(client),
                request.getRedirectUri(),
                RedirectUriPolicy.host(request.getRedirectUri()),
                RedirectUriPolicy.isLoopbackOnly(client.redirectUriList()),
                request.getResource(),
                OAuthMapper.toScopeGroups(requested),
                memberships.stream()
                        .map(workspace ->
                                new ConsentWorkspaceResponse(
                                        workspace.id(),
                                        workspace.name(),
                                        workspace.role(),
                                        OAuthScopes.grantable(workspace.role(), requested).stream()
                                                .map(Permission::value)
                                                .toList(),
                                        granted.contains(workspace.id())))
                        .toList(),
                existing.map(grant ->
                                new ConsentExistingConnectionResponse(
                                        grant.getId(),
                                        memberships.stream()
                                                .map(WorkspaceSummaryResponse::id)
                                                .filter(granted::contains)
                                                .toList(),
                                        OAuthMapper.scopes(grant.getScopes()),
                                        grant.getCreatedAt()))
                        .orElse(null),
                request.getExpiresAt());
    }

    private String applyDecision(
            OAuthAuthorizationRequest request,
            OAuthClient client,
            UUID userId,
            AuthorizationDecisionRequest decision) {
        if (!Boolean.TRUE.equals(decision.approve())) {
            request.setStatus(AuthorizationRequestStatus.DENIED);
            request.setUserId(userId);

            return clientError(
                    request.getRedirectUri(),
                    request.getState(),
                    new OAuthException(OAuthError.ACCESS_DENIED, "The user denied access."));
        }

        Map<UUID, Role> chosen = chosenWorkspaces(userId, decision.workspaceIds());
        Set<Permission> granted = grantedScopes(request, chosen.values(), decision.scopes());
        String code = OAuthTokens.authorizationCode();

        request.setStatus(AuthorizationRequestStatus.APPROVED);
        request.setUserId(userId);
        request.setGrantedWorkspaceIds(WorkspaceIdList.format(chosen.keySet()));
        request.setGrantedScopes(OAuthScopes.format(granted));
        request.setCodeHash(Hashes.sha256Hex(code));
        request.setExpiresAt(clock.instant().plus(properties.authorizationCodeTtl()));
        chosen.keySet()
                .forEach(workspaceId ->
                        audit.record(
                                workspaceId,
                                "oauth.client.authorized",
                                "oauth_client",
                                client.getId()));

        return QueryUris.withQuery(
                request.getRedirectUri(),
                QueryUris.parameters(
                        "code", code, "state", request.getState(), "iss", endpoints.issuer()));
    }

    private String store(AuthorizeParameters parameters, String redirectUri) {
        if (!"code".equals(parameters.responseType())) {
            throw new OAuthException(
                    OAuthError.UNSUPPORTED_RESPONSE_TYPE, "Only response_type=code is supported.");
        }

        if (!Pkce.S256.equals(parameters.codeChallengeMethod())
                || !Pkce.isValidChallenge(parameters.codeChallenge())) {
            throw new OAuthException(
                    OAuthError.INVALID_REQUEST,
                    "PKCE is required: send code_challenge with code_challenge_method=S256.");
        }

        if (parameters.state() != null && parameters.state().length() > MAX_STATE_LENGTH) {
            throw new OAuthException(OAuthError.INVALID_REQUEST, "state is too long.");
        }

        if (parameters.resource() != null && !endpoints.isMcpResource(parameters.resource())) {
            throw new OAuthException(
                    OAuthError.INVALID_TARGET, "resource must be the MCP server URL.");
        }

        Set<Permission> requested = OAuthScopes.parse(parameters.scope());
        String handle = OAuthTokens.requestHandle();
        OAuthAuthorizationRequest request =
                new OAuthAuthorizationRequest(
                        Hashes.sha256Hex(handle),
                        parameters.clientId(),
                        redirectUri,
                        parameters.state(),
                        parameters.codeChallenge(),
                        OAuthScopes.format(requested.isEmpty() ? OAuthScopes.SUPPORTED : requested),
                        endpoints.mcpResource(),
                        clock.instant().plus(properties.authorizationRequestTtl()));
        requests.save(request);

        return handle;
    }

    /**
     * The redirect URI to use: the requested one when it is registered (or, for a metadata document
     * client that is not stored yet, when it is acceptable; it is checked against the document on
     * the consent screen), or the only registered one when none was sent.
     */
    private static Optional<String> redirectUri(Optional<OAuthClient> client, String requested) {
        if (client.isEmpty()) {
            return requested != null && RedirectUriPolicy.isAllowed(requested)
                    ? Optional.of(requested)
                    : Optional.empty();
        }

        List<String> registered = client.get().redirectUriList();

        if (requested == null) {
            return registered.size() == 1 ? Optional.of(registered.getFirst()) : Optional.empty();
        }

        return RedirectUriPolicy.matches(registered, requested)
                ? Optional.of(requested)
                : Optional.empty();
    }

    private OAuthClient clientForConsent(OAuthAuthorizationRequest request, UUID userId) {
        OAuthClient client;

        try {
            client = clients.resolveForConsent(request.getClientIdentifier(), userId);
        } catch (OAuthException exception) {
            throw exception.error() == OAuthError.TEMPORARILY_UNAVAILABLE
                    ? new ApiException(ErrorCode.RATE_LIMITED, exception.description())
                    : ApiException.precondition(exception.description());
        }

        if (!RedirectUriPolicy.matches(client.redirectUriList(), request.getRedirectUri())) {
            throw ApiException.precondition("The redirect URI is not registered for this client.");
        }

        return client;
    }

    /** The chosen workspaces with the user's role in each; the user must belong to all. */
    private Map<UUID, Role> chosenWorkspaces(UUID userId, List<UUID> workspaceIds) {
        if (workspaceIds == null || workspaceIds.isEmpty()) {
            throw ApiException.invalidField(
                    "workspaceIds", "REQUIRED", "select at least one workspace");
        }

        Map<UUID, Role> chosen = new LinkedHashMap<>();

        for (UUID workspaceId : workspaceIds) {
            Role role =
                    roles.roleOf(userId, workspaceId)
                            .orElseThrow(() ->
                                    ApiException.invalidField(
                                            "workspaceIds",
                                            "NOT_A_MEMBER",
                                            "contains a workspace you do not belong to"));
            chosen.put(workspaceId, role);
        }

        return chosen;
    }

    /**
     * The chosen scopes, when each was requested and the user's role in at least one chosen
     * workspace holds it; at use time they are limited to the role in the workspace a call
     * addresses.
     */
    private Set<Permission> grantedScopes(
            OAuthAuthorizationRequest request, Collection<Role> roleList, List<String> values) {
        if (values == null || values.isEmpty()) {
            throw ApiException.invalidField("scopes", "REQUIRED", "select at least one scope");
        }

        Set<Permission> chosen =
                OAuthScopes.parseStrict(values)
                        .orElseThrow(() ->
                                ApiException.invalidField(
                                        "scopes", "UNKNOWN", "contains an unknown scope"));
        Set<Permission> requested = OAuthScopes.parse(request.getRequestedScopes());
        Set<Permission> grantable = EnumSet.noneOf(Permission.class);
        roleList.forEach(role -> grantable.addAll(OAuthScopes.grantable(role, requested)));

        if (!grantable.containsAll(chosen)) {
            throw ApiException.invalidField(
                    "scopes",
                    "NOT_GRANTABLE",
                    "contains a scope that was not requested or that your role does not hold");
        }

        return chosen;
    }

    private OAuthAuthorizationRequest pending(Optional<OAuthAuthorizationRequest> request) {
        OAuthAuthorizationRequest found =
                request.orElseThrow(() -> ApiException.notFound("Authorization request"));
        Instant now = clock.instant();

        if (!found.isPending(now)) {
            throw ApiException.conflict(
                    "The authorization request was already decided or has expired; start again"
                            + " from the client.");
        }

        return found;
    }

    private String consentPage(String handle) {
        return QueryUris.withQuery(
                properties.consentUrl(), QueryUris.parameters("request", handle));
    }

    private String consentError(OAuthError error) {
        return QueryUris.withQuery(
                properties.consentUrl(), QueryUris.parameters("error", error.code()));
    }

    private String clientError(String redirectUri, String state, OAuthException exception) {
        return QueryUris.withQuery(
                redirectUri,
                QueryUris.parameters(
                        "error",
                        exception.error().code(),
                        "error_description",
                        exception.description(),
                        "state",
                        state,
                        "iss",
                        endpoints.issuer()));
    }

    private static String hash(String handle) {
        return Hashes.sha256Hex(handle == null ? "" : handle);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
