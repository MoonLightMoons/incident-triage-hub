package com.g01.incident.service.temporary;

import com.g01.incident.mapper.CollaborationMapper;
import com.g01.incident.service.port.ActionPort;
import com.g01.incident.service.port.AssessmentPort;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 临时协作实现的装配点。
 *
 * <p><b>成员 C 的接入方式：</b>在你的 Service 上实现 {@link AssessmentPort} 或 {@link ActionPort}
 * 并注册为 Spring Bean 即可；本类中的两个 Bean 带有 {@code @ConditionalOnMissingBean}，
 * 会因“已存在同类型实现”而不再装配。若出现 {@code NoUniqueBeanDefinitionException}
 * （说明两个 Bean 同时注册），直接删除本文件与 {@code TemporaryAssessmentAdapter}、
 * {@code TemporaryActionAdapter}，并清理 {@code CollaborationMapper} 中第 3、4 节。
 */
@Configuration
public class TemporaryCollaborationConfig {

    @Bean
    @ConditionalOnMissingBean(AssessmentPort.class)
    public AssessmentPort temporaryAssessmentPort(CollaborationMapper collaborationMapper, Clock clock) {
        return new TemporaryAssessmentAdapter(collaborationMapper, clock);
    }

    @Bean
    @ConditionalOnMissingBean(ActionPort.class)
    public ActionPort temporaryActionPort(CollaborationMapper collaborationMapper) {
        return new TemporaryActionAdapter(collaborationMapper);
    }
}
