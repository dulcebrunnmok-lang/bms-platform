package com.bms.platform.iam.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.iam.infra.entity.PermissionEntity;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 权限码字典 Mapper（全局表）。
 */
@Mapper
public interface PermissionMapper extends BaseMapper<PermissionEntity> {

    @Select("<script>SELECT code FROM iam_permission WHERE code IN "
            + "<foreach collection='codes' item='code' open='(' separator=',' close=')'>#{code}</foreach>"
            + "</script>")
    List<String> selectExistingCodes(@Param("codes") Collection<String> codes);
}
