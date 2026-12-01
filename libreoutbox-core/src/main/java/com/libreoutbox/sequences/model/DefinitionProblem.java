// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.model;

/**
 * A problem of a sequence definition.
 *
 * @param path the dotted location, such as {@code steps.welcome.next} (empty for the whole
 *     definition)
 * @param message a human-readable description
 */
public record DefinitionProblem(String path, String message) {}
