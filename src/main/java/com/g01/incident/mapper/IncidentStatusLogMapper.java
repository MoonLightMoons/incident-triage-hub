package com.g01.incident.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.g01.incident.model.entity.IncidentStatusLog;

/**
 * 状态变更日志 Mapper（成员 B 主责）。
 *
 * <p>只做追加写入与按工单读取：日志是审计证据，<b>不存在更新与删除入口</b>。
 * 写入必须发生在状态流转的同一事务内，见 {@code IncidentCommandService}。
 */
public interface IncidentStatusLogMapper extends BaseMapper<IncidentStatusLog> {
}
