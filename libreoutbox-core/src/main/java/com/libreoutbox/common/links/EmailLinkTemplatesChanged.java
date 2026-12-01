// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.common.links;

import java.util.UUID;

/** Published when a workspace's email link templates change, so cached links are evicted. */
public record EmailLinkTemplatesChanged(UUID workspaceId) {}
