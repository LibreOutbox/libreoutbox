// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.templates.service;

import com.libreoutbox.common.directory.WorkspaceDirectory;
import com.libreoutbox.common.directory.WorkspaceDirectory.WorkspaceInfo;
import com.libreoutbox.common.links.EmailLinks;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Builds the variables templates see: {@code contact}, {@code data}, {@code unsubscribeUrl}, {@code
 * campaign} (from the caller) and {@code workspace.name} (always taken from the workspace, never
 * from the caller).
 */
@Component
public class TemplateVariables {
    public static final String CONTACT = "contact";
    public static final String DATA = "data";
    public static final String WORKSPACE = "workspace";
    public static final String UNSUBSCRIBE_URL = "unsubscribeUrl";
    static final String ATTRIBUTES = "attributes";

    private final WorkspaceDirectory workspaces;
    private final EmailLinks links;

    public TemplateVariables(WorkspaceDirectory workspaces, EmailLinks links) {
        this.workspaces = workspaces;
        this.links = links;
    }

    /** The caller's variables with the workspace added. */
    public Map<String, Object> forSend(UUID workspaceId, Map<String, ?> variables) {
        return forSend(workspace(workspaceId), variables);
    }

    /**
     * The caller's variables with workspace variables looked up once per batch ({@link
     * #workspace(UUID)}).
     */
    public Map<String, Object> forSend(Map<String, Object> workspace, Map<String, ?> variables) {
        Map<String, Object> model = new LinkedHashMap<>();

        if (variables != null) {
            model.putAll(variables);
        }

        model.put(WORKSPACE, workspace);

        return model;
    }

    /**
     * Variables for previews and test sends, with the workspace's inert placeholder unsubscribe
     * link (token {@code preview}).
     */
    public Map<String, Object> forPreview(
            UUID workspaceId, Map<String, Object> contact, Map<String, Object> data) {
        Map<String, Object> model = new LinkedHashMap<>();
        model.put(CONTACT, sampleContact(contact));
        model.put(DATA, data == null ? Map.of() : data);
        model.put(UNSUBSCRIBE_URL, links.previewUnsubscribe(workspaceId));
        model.put(WORKSPACE, workspace(workspaceId));

        return model;
    }

    /** The workspace variables templates see ({@code workspace.name}). */
    public Map<String, Object> workspace(UUID workspaceId) {
        String name = workspaces.find(workspaceId).map(WorkspaceInfo::name).orElse("");

        return Map.of("name", name);
    }

    /**
     * The sample contact with an {@code attributes} object, like every real contact: the renderer
     * lets a path end in a missing field ({@code {{#if contact.attributes.nickname}}}) but not run
     * through a missing object.
     */
    private static Map<String, Object> sampleContact(Map<String, Object> contact) {
        Map<String, Object> sample = new LinkedHashMap<>();

        if (contact != null) {
            sample.putAll(contact);
        }

        sample.putIfAbsent(ATTRIBUTES, Map.of());

        return sample;
    }
}
