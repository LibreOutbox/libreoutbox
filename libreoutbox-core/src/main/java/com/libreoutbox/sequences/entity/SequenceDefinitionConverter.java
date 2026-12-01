// SPDX-License-Identifier: AGPL-3.0-only
// Copyright (C) 2026 The LibreOutbox Authors

package com.libreoutbox.sequences.entity;

import com.libreoutbox.common.json.Json;
import com.libreoutbox.sequences.model.SequenceDefinition;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores a sequence definition as JSON text. */
@Converter
public class SequenceDefinitionConverter implements AttributeConverter<SequenceDefinition, String> {
    @Override
    public String convertToDatabaseColumn(SequenceDefinition definition) {
        return Json.write(definition);
    }

    @Override
    public SequenceDefinition convertToEntityAttribute(String json) {
        return Json.read(json, SequenceDefinition.class);
    }
}
