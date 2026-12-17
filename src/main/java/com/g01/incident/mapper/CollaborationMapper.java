package com.g01.incident.mapper;

import com.g01.incident.model.row.ActionInsertRow;
import com.g01.incident.model.row.AssessmentInsertRow;
import com.g01.incident.model.row.AssetRow;
import com.g01.incident.model.vo.ActionVO;
import com.g01.incident.model.vo.AssessmentVO;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 跨模块引用 Mapper（成员 B 维护）。
 *
 * <p>这个接口只承载 B 主线<b>不得不</b>触碰的其他成员表：
 * <ul>
 *   <li>资产与分级规则（成员 A）：只读，用于上报时的资产启用校验与评估基础分映射；</li>
 *   <li>评估记录与处置记录（成员 C）：<b>临时</b>读写实现，等 C 提供
 *       {@code AssessmentPort} / {@code ActionPort} 的正式 Bean 后，本接口中
 *       评估与处置相关方法即可整体删除。</li>
 * </ul>
 *
 * <p>所有写方法都要求调用方已在事务中（由 {@code IncidentCommandService} 保证）。
 */
public interface CollaborationMapper {

    AssetRow selectAssetById(@Param("id") long id);

    /** 事务内共享锁重查资产：防止“上报途中资产被停用”的竞态。 */
    AssetRow selectAssetForShare(@Param("id") long id);

    /** 按影响分命中当前分级字典的等级编码；区间异常时返回 null。 */
    String selectSeverityCodeByScore(@Param("score") int score);

    int insertAssessment(AssessmentInsertRow row);

    AssessmentVO selectAssessmentById(@Param("assessmentId") long assessmentId);

    AssessmentVO selectFirstAssessment(@Param("incidentId") long incidentId);

    List<AssessmentVO> selectAssessments(@Param("incidentId") long incidentId,
                                         @Param("offset") long offset,
                                         @Param("size") long size);

    long countAssessments(@Param("incidentId") long incidentId);

    int markAssessmentAdopted(@Param("assessmentId") long assessmentId);

    int insertAction(ActionInsertRow row);

    /** 按主键读取处置记录，用于 #28 追加成功后回显。 */
    ActionVO selectActionById(@Param("actionId") long actionId);
}
