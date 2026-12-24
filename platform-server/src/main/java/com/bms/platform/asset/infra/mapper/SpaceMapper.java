package com.bms.platform.asset.infra.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.bms.platform.asset.infra.entity.SpaceEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 空间 Mapper：普通查询由 MyBatis-Plus 生成（自动附加 project_id）。
 *
 * <p>移动子树需要按 id 逐行改写 path/depth，这里显式带上 project_id 与 deleted 条件。
 */
@Mapper
public interface SpaceMapper extends BaseMapper<SpaceEntity> {

    /** 移动子树时重算单个空间的物化路径与深度。 */
    @Update("UPDATE space SET path = #{path}, depth = #{depth}, updated_at = CURRENT_TIMESTAMP "
            + "WHERE id = #{id} AND project_id = #{projectId} AND deleted = FALSE")
    int updatePath(@Param("projectId") long projectId, @Param("id") long id,
            @Param("path") String path, @Param("depth") int depth);
}
