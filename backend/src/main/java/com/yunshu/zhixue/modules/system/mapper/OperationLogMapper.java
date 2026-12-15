package com.yunshu.zhixue.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yunshu.zhixue.modules.system.entity.OperationLog;
import org.apache.ibatis.annotations.Delete;

/**
 * 操作日志 Mapper。
 */
public interface OperationLogMapper extends BaseMapper<OperationLog> {

    /**
     * 物理删除全部操作日志（清空日志 A-G04 专用）。
     */
    @Delete("DELETE FROM operation_log WHERE id > 0")
    int deleteAll();
}
