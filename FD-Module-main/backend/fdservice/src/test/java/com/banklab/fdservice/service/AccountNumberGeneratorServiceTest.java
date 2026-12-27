package com.banklab.fdservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.banklab.fdservice.entity.FdAccountSequence;
import com.banklab.fdservice.repository.FdAccountSequenceRepository;

@ExtendWith(MockitoExtension.class)
class AccountNumberGeneratorServiceTest {

    @Mock private FdAccountSequenceRepository sequenceRepository;
    @InjectMocks private AccountNumberGeneratorService generator;

    @Test
    void followsManualPatternBranchSeqCheckDigit() {
        FdAccountSequence seq = FdAccountSequence.builder()
                .branchCd("001").prefix("FD").lastSeq(2L).seqWidth(6).build();
        when(sequenceRepository.lockByBranchCd("001")).thenReturn(Optional.of(seq));

        // "001".hashCode() = 47665; (47665 + 3) % 9 = 4
        assertThat(generator.generate("001")).isEqualTo("FD0010000034");
        assertThat(seq.getLastSeq()).isEqualTo(3L);
    }

    @Test
    void checksumUsesManualFormula() {
        assertThat(AccountNumberGeneratorService.calculateChecksum("001", 1)).isEqualTo("2");
        assertThat(AccountNumberGeneratorService.calculateChecksum("101", 7))
                .isEqualTo(String.valueOf(("101".hashCode() + 7) % 9));
    }
}
