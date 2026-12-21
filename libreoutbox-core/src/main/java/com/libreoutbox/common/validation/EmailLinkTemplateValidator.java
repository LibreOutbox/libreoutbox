// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.validation;

import com.libreoutbox.common.api.dto.FieldErrorResponse;
import com.libreoutbox.common.config.LibreOutboxProperties;
import com.libreoutbox.common.error.ApiException;
import com.libreoutbox.common.error.ErrorCode;
import com.libreoutbox.common.links.EmailLink;
import com.libreoutbox.common.links.LinkTemplate;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Validates email link templates, which LibreOutbox puts into emails and headers but never calls
 * itself (so, unlike webhook URLs, the host is not resolved or checked against the SSRF policy).
 * The scheme rule matches the webhook URL validator: {@code https}, or plain {@code http} when the
 * instance allows private networks (local development) or for loopback hosts.
 *
 * <ul>
 *   <li>at most {@value #MAX_LENGTH} characters of printable ASCII: no spaces, CR, LF or other
 *       control characters, so a link can never break out of the {@code <url>} of a {@code
 *       List-Unsubscribe} header or an HTML attribute (non-ASCII must be percent-encoded);
 *   <li>an absolute URL with a host, without user information or fragment;
 *   <li>{@code {token}} exactly once, {@code {index}} exactly once in click tracking templates and
 *       nowhere else; unsubscribe links may instead (or as well) contain one {@code
 *       {contact.attributes.<key>}} and optionally {@code {message.id}}, each placeholder at most
 *       once; no other {@code {...}}; placeholders only in the path or query.
 * </ul>
 *
 * <p>LibreOutbox does not verify that the workspace owns the template's domain: templates are set
 * by workspace administrators, who are responsible for pointing them at their own systems.
 */
@Component
public class EmailLinkTemplateValidator {
    public static final int MAX_LENGTH = 500;

    public static final String LENGTH = "LENGTH";
    public static final String INVALID = "INVALID";
    public static final String INSECURE_URL = "INSECURE_URL";
    public static final String PLACEHOLDER_MISSING = "PLACEHOLDER_MISSING";
    public static final String PLACEHOLDER_DUPLICATE = "PLACEHOLDER_DUPLICATE";
    public static final String PLACEHOLDER_UNKNOWN = "PLACEHOLDER_UNKNOWN";
    public static final String PLACEHOLDER_IN_HOST = "PLACEHOLDER_IN_HOST";

    private static final Pattern SCHEME_AND_AUTHORITY =
            Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*://");
    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9.]+$|^\\[[0-9A-Fa-f:.]+]$");

    private final boolean allowHttp;

    public EmailLinkTemplateValidator(LibreOutboxProperties properties) {
        this.allowHttp = properties.network().allowPrivateNetworks();
    }

    /** A validation failure of one template. */
    public record Problem(String code, String message) {}

    /**
     * Checks the templates; throws {@code VALIDATION_FAILED} with one field error per invalid
     * template, named {@code fieldPrefix} plus the link's field.
     */
    public void validate(Map<EmailLink, String> templates, String fieldPrefix) {
        List<FieldErrorResponse> errors = new ArrayList<>();

        templates.forEach((link, template) ->
                check(link, template, allowHttp)
                        .ifPresent(problem ->
                                errors.add(
                                        new FieldErrorResponse(
                                                fieldPrefix + link.field(),
                                                problem.code(),
                                                problem.message()))));

        if (!errors.isEmpty()) {
            throw new ApiException(
                    ErrorCode.VALIDATION_FAILED,
                    ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    errors);
        }
    }

    /** The first problem of a template, or empty when it is valid. */
    public static Optional<Problem> check(EmailLink link, String template, boolean allowHttp) {
        if (template.length() > MAX_LENGTH) {
            return problem(LENGTH, "must be at most " + MAX_LENGTH + " characters");
        }

        if (!template.chars().allMatch(c -> c > 0x20 && c < 0x7F)) {
            return problem(
                    INVALID,
                    "must contain only printable ASCII characters without spaces or line breaks;"
                            + " percent-encode others");
        }

        Optional<Problem> placeholders = checkPlaceholders(link, template);

        return placeholders.isPresent() ? placeholders : checkUrl(template, allowHttp);
    }

    private static Optional<Problem> checkPlaceholders(EmailLink link, String template) {
        boolean unsubscribe =
                link == EmailLink.UNSUBSCRIBE || link == EmailLink.ONE_CLICK_UNSUBSCRIBE;
        String required =
                switch (link) {
                    case ONE_CLICK_UNSUBSCRIBE, UNSUBSCRIBE ->
                            "{token} and/or one {contact.attributes.key}";
                    case CLICK_TRACKING -> "{token} and {index}";
                    default -> "{token}";
                };
        int attributes =
                unsubscribe
                        ? (int) LinkTemplate.CONTACT_ATTRIBUTE.matcher(template).results().count()
                        : 0;
        String withoutAttributes =
                unsubscribe
                        ? LinkTemplate.CONTACT_ATTRIBUTE.matcher(template).replaceAll("a")
                        : template;
        int messageIds = unsubscribe ? occurrences(withoutAttributes, LinkTemplate.MESSAGE_ID) : 0;
        String credentials =
                unsubscribe
                        ? withoutAttributes.replace(LinkTemplate.MESSAGE_ID, "m")
                        : withoutAttributes;
        int tokens = occurrences(credentials, LinkTemplate.TOKEN);
        int indexes = occurrences(credentials, LinkTemplate.INDEX);
        String rest = credentials.replace(LinkTemplate.TOKEN, "t").replace(LinkTemplate.INDEX, "0");

        if (rest.indexOf('{') >= 0 || rest.indexOf('}') >= 0 || (!link.indexed() && indexes > 0)) {
            return problem(
                    PLACEHOLDER_UNKNOWN,
                    "allowed placeholders: "
                            + required
                            + (unsubscribe ? ", optionally {message.id}" : ""));
        }

        if (tokens + attributes == 0 || (link.indexed() && indexes == 0)) {
            return problem(PLACEHOLDER_MISSING, "must contain " + required);
        }

        if (tokens > 1 || indexes > 1 || attributes > 1 || messageIds > 1) {
            return problem(PLACEHOLDER_DUPLICATE, "must contain each placeholder only once");
        }

        int authorityStart = authorityStart(template);
        int authorityEnd = authorityEnd(template, authorityStart);

        if (authorityStart >= 0 && template.substring(0, authorityEnd).indexOf('{') >= 0) {
            return problem(
                    PLACEHOLDER_IN_HOST,
                    "may only contain placeholders in the path or query, never in the host");
        }

        return Optional.empty();
    }

    private static Optional<Problem> checkUrl(String template, boolean allowHttp) {
        URI uri;

        try {
            uri =
                    new URI(
                            LinkTemplate.CONTACT_ATTRIBUTE
                                    .matcher(template)
                                    .replaceAll("a")
                                    .replace(LinkTemplate.TOKEN, "t")
                                    .replace(LinkTemplate.MESSAGE_ID, "m")
                                    .replace(LinkTemplate.INDEX, "0"));
        } catch (URISyntaxException exception) {
            return problem(INVALID, "must be a valid URL");
        }

        if (!uri.isAbsolute() || uri.isOpaque() || authorityStart(template) < 0) {
            return problem(
                    INVALID, "must be an absolute URL such as https://links.example.com/u/{token}");
        }

        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        boolean http = "http".equals(scheme);

        if (!"https".equals(scheme) && !http) {
            return problem(INSECURE_URL, "must use https");
        }

        if (uri.getHost() == null || uri.getHost().isBlank()) {
            return problem(INVALID, "must contain a host");
        }

        if (http && !allowHttp && !isLoopback(uri.getHost())) {
            return problem(INSECURE_URL, "must use https");
        }

        if (uri.getRawUserInfo() != null) {
            return problem(INVALID, "must not contain user information");
        }

        if (uri.getRawFragment() != null || template.indexOf('#') >= 0) {
            return problem(INVALID, "must not contain a fragment");
        }

        return Optional.empty();
    }

    /** Loopback by name or literal address; host names are never resolved. */
    static boolean isLoopback(String host) {
        String name = host.toLowerCase(Locale.ROOT);

        if (name.equals("localhost") || name.endsWith(".localhost")) {
            return true;
        }

        if (!IP_LITERAL.matcher(name).matches()) {
            return false;
        }

        String literal = name.startsWith("[") ? name.substring(1, name.length() - 1) : name;

        try {
            return InetAddress.ofLiteral(literal).isLoopbackAddress();
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    /** Where the authority starts after {@code scheme://}, or -1 without one. */
    private static int authorityStart(String template) {
        var matcher = SCHEME_AND_AUTHORITY.matcher(template);

        return matcher.find() ? matcher.end() : -1;
    }

    private static int authorityEnd(String template, int start) {
        if (start < 0) {
            return 0;
        }

        for (int index = start; index < template.length(); index++) {
            char character = template.charAt(index);

            if (character == '/' || character == '?' || character == '#') {
                return index;
            }
        }

        return template.length();
    }

    private static int occurrences(String text, String part) {
        int count = 0;
        int from = text.indexOf(part);

        while (from >= 0) {
            count++;
            from = text.indexOf(part, from + part.length());
        }

        return count;
    }

    private static Optional<Problem> problem(String code, String message) {
        return Optional.of(new Problem(code, message));
    }
}
