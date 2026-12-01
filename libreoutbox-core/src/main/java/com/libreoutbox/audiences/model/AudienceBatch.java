// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.audiences.model;

import com.libreoutbox.contacts.model.ContactSnapshot;
import java.util.List;
import java.util.UUID;

/**
 * Eligible contacts of one step of an incremental audience scan.
 *
 * @param contacts eligible contacts in id order
 * @param cursor pass to the next call to continue after the last scanned contact
 * @param done whether every contact has been scanned
 */
public record AudienceBatch(List<ContactSnapshot> contacts, UUID cursor, boolean done) {
    public AudienceBatch {
        contacts = List.copyOf(contacts);
    }
}
