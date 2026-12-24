package com.bms.platform.shared.mybatis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

/**
 * PostgreSQL {@code jsonb} 字段的 MyBatis 类型处理器。
 *
 * <p>写入使用 {@link Types#OTHER}（jsonb），读取使用 {@link ResultSet#getString}，
 * 因此不需要在编译期依赖 PostgreSQL 驱动。
 *
 * <p>字段 Schema 校验应在写入前由 {@code JsonSchemaValidator} 完成，本类只负责序列化。
 *
 * @param <T> 目标 Java 类型
 */
@MappedTypes(Object.class)
public class JsonbTypeHandler<T> extends BaseTypeHandler<T> {

    private static final ObjectMapper DEFAULT_MAPPER = new ObjectMapper();

    private final Class<T> type;
    private final ObjectMapper objectMapper;

    public JsonbTypeHandler(Class<T> type) {
        this(type, DEFAULT_MAPPER);
    }

    public JsonbTypeHandler(Class<T> type, ObjectMapper objectMapper) {
        this.type = type;
        this.objectMapper = objectMapper;
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, T parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, toJson(parameter), Types.OTHER);
    }

    @Override
    public T getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return fromJson(rs.getString(columnName));
    }

    @Override
    public T getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return fromJson(rs.getString(columnIndex));
    }

    @Override
    public T getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return fromJson(cs.getString(columnIndex));
    }

    private String toJson(T value) throws SQLException {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new SQLException("jsonb 序列化失败: " + type.getSimpleName(), ex);
        }
    }

    private T fromJson(String json) throws SQLException {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException ex) {
            throw new SQLException("jsonb 反序列化失败: " + type.getSimpleName(), ex);
        }
    }
}
