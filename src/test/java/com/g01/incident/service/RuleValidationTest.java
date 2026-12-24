package com.g01.incident.service;

import com.g01.incident.exception.BusinessException;
import com.g01.incident.dto.Band;
import com.g01.incident.security.PasswordPolicy;
import java.util.List;
import org.junit.jupiter.api.Test;

import static com.g01.incident.common.enums.SeverityCode.*;
import static org.assertj.core.api.Assertions.*;

class RuleValidationTest {
    private final Band high = new Band(P0,85,100);
    private final Band medium = new Band(P1,65,84);
    private final Band low = new Band(P2,40,64);
    private final Band last = new Band(P3,0,39);

    @Test
    void acceptsUnorderedContinuousBands() {
        assertThat(CatalogService.validateBands(List.of(last, high, low, medium)))
                .containsOnlyKeys(P0,P1,P2,P3);
    }

    @Test
    void rejectsDuplicateGapOverlapAndMissingEndpoints() {
        for (var bands : List.of(List.of(high,medium,low,low), List.of(high,medium,last),
                List.of(high,medium,new Band(P2,40,63),last),
                List.of(high,medium,new Band(P2,40,65),last),
                List.of(high,medium,low,new Band(P3,1,39)),
                List.of(new Band(P0,85,99),medium,low,last))) {
            assertThatThrownBy(() -> CatalogService.validateBands(bands)).isInstanceOf(BusinessException.class);
        }
    }

    @Test
    void enforcesBcryptByteLimitWithoutTrimming() {
        assertThat(PasswordPolicy.validPassword("密".repeat(24))).isTrue();
        assertThat(PasswordPolicy.validPassword("密".repeat(25))).isFalse();
        assertThat(PasswordPolicy.validPassword("1234567 ")).isTrue();
    }
}
