package com.personalworkbench.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.personalworkbench.entity.Capability;
import org.apache.ibatis.annotations.Mapper;

/**
 * 能力库条目 Mapper
 */
@Mapper
public interface CapabilityMapper extends BaseMapper<Capability> {
}
