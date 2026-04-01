package com.fundadvisor.advice.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fundadvisor.advice.entity.AdviceTaskEntity;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AdviceTaskMapper extends BaseMapper<AdviceTaskEntity> {
}
