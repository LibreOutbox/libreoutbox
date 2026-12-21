// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.error;

import com.libreoutbox.common.api.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Replaces Spring Boot's whitelabel error endpoint, so failures outside controllers (servlet
 * container errors, {@code sendError} calls) use the shared error shape too. The original exception
 * is never exposed; only its status maps to a generic code.
 */
@Hidden
@Controller
public class ServletErrorController implements ErrorController {
    static final String PATH = "/error";

    private final ErrorResponses errors;

    public ServletErrorController(ErrorResponses errors) {
        this.errors = errors;
    }

    @PreAuthorize("permitAll()")
    @RequestMapping(PATH)
    @ResponseBody
    public ResponseEntity<ErrorResponse> error(HttpServletRequest request) {
        ErrorCode code = ErrorCode.ofStatus(status(request));
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        String path = uri == null ? request.getRequestURI() : uri.toString();

        return ResponseEntity.status(code.status())
                .body(errors.create(code, code.defaultMessage(), null, List.of(), request, path));
    }

    private static int status(HttpServletRequest request) {
        Object status = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);

        return status instanceof Integer value ? value : 500;
    }
}
