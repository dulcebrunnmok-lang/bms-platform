package com.bms.platform.asset.app;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.bms.platform.asset.app.view.UnitDefView;
import com.bms.platform.asset.infra.entity.UnitDefEntity;
import com.bms.platform.asset.infra.mapper.UnitDefMapper;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 字典查询：单位字典（domain-model 7.4，全局表）。
 */
@Service
public class DictionaryService {

    private final UnitDefMapper unitDefMapper;

    public DictionaryService(UnitDefMapper unitDefMapper) {
        this.unitDefMapper = unitDefMapper;
    }

    /** GET /units。 */
    public List<UnitDefView> units() {
        return unitDefMapper.selectList(Wrappers.lambdaQuery(UnitDefEntity.class)
                        .orderByAsc(UnitDefEntity::getCode))
                .stream()
                .map(unit -> new UnitDefView(unit.getCode(), unit.getSymbol(), unit.getQuantity(),
                        unit.getSiFactor(), unit.getSiOffset()))
                .toList();
    }
}
