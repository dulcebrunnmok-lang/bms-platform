package com.bms.platform.shared.mybatis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JsonbTypeHandlerTest {

    private final JsonbTypeHandler<Map<String, Object>> handler =
            new JsonbTypeHandler<>(rawMapClass(), new ObjectMapper());

    @Test
    void setNonNullParameter_shouldWriteJsonAsJsonbType() throws Exception {
        PreparedStatement statement = mock(PreparedStatement.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(statement.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL");

        handler.setNonNullParameter(statement, 2, Map.of("unit", "℃"), null);

        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(statement).setObject(eq(2), captor.capture(), eq(Types.OTHER));
        assertThat((String) captor.getValue()).contains("\"unit\":\"℃\"");
    }

    @Test
    void getNullableResult_whenColumnHasJson_shouldDeserialize() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(anyString())).thenReturn("{\"unit\":\"kPa\"}");

        Map<String, Object> value = handler.getNullableResult(rs, "params");

        assertThat(value).containsEntry("unit", "kPa");
    }

    @Test
    void getNullableResult_whenColumnNull_shouldReturnNull() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(anyInt())).thenReturn(null);

        assertThat(handler.getNullableResult(rs, 1)).isNull();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Class<Map<String, Object>> rawMapClass() {
        return (Class) Map.class;
    }
}
