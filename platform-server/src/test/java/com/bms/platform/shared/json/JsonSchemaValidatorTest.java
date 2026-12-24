package com.bms.platform.shared.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bms.platform.shared.error.BizException;
import com.bms.platform.shared.error.FieldErrorDetail;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonSchemaValidatorTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TempDir
    Path tempDir;

    private JsonSchemaValidator validator;

    @BeforeEach
    void setUp() throws IOException {
        Path schemaDir = tempDir.resolve("schemas");
        Files.createDirectories(schemaDir);
        Files.writeString(schemaDir.resolve("point_transform.json"), """
                {
                  "$schema": "https://json-schema.org/draft/2020-12/schema",
                  "type": "object",
                  "required": ["kind", "scale"],
                  "properties": {
                    "kind": {"enum": ["LINEAR", "RANGE"]},
                    "scale": {"type": "number"}
                  },
                  "additionalProperties": false
                }
                """);
        validator = new JsonSchemaValidator(JsonSchemaValidator.directory(schemaDir));
    }

    @Test
    void validate_whenDocumentMatches_shouldPass() throws IOException {
        validator.validate("point_transform", MAPPER.readTree("{\"kind\":\"LINEAR\",\"scale\":0.1}"));
    }

    @Test
    void validate_whenRequiredFieldMissing_shouldThrowWithFieldErrors() throws IOException {
        assertThatThrownBy(() -> validator.validate("point_transform",
                MAPPER.readTree("{\"kind\":\"LINEAR\"}")))
                .isInstanceOf(BizException.class)
                .satisfies(ex -> {
                    List<FieldErrorDetail> errors = ((BizException) ex).errors();
                    assertThat(errors).isNotEmpty();
                    assertThat(errors.get(0).message()).contains("scale");
                });
    }

    @Test
    void validate_whenEnumViolated_shouldThrow() throws IOException {
        assertThatThrownBy(() -> validator.validate("point_transform",
                MAPPER.readTree("{\"kind\":\"EXP\",\"scale\":1}")))
                .isInstanceOf(BizException.class);
    }

    @Test
    void validate_whenSchemaMissing_shouldThrowIllegalState() throws IOException {
        assertThatThrownBy(() -> validator.validate("unknown_schema", MAPPER.readTree("{}")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validate_whenSchemaUsesContractNaming_shouldResolveWithoutSuffix() throws IOException {
        Files.writeString(tempDir.resolve("schemas").resolve("channel.params.schema.json"), """
                {"type": "object", "required": ["timeoutMs"]}
                """);

        validator.validate("channel.params", MAPPER.readTree("{\"timeoutMs\": 3000}"));
    }
}
