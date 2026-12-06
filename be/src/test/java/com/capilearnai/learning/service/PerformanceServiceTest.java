package com.capilearnai.learning.service;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.persistence.TierHistoryRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PerformanceServiceTest {

    private final LearnerStateService states = mock(LearnerStateService.class);
    private final AttemptAnswerRepository answers = mock(AttemptAnswerRepository.class);
    private final TierHistoryRepository history = mock(TierHistoryRepository.class);
    private final QuizAttemptRepository attempts = mock(QuizAttemptRepository.class);
    private final PerformanceService service = new PerformanceService(states, answers, history, attempts);

    @Test
    void cannotReadMistakesOfAnotherStudentsAttempt() {
        when(attempts.findOwned(42L, 20L)).thenReturn(Optional.empty());

        Throwable thrown = catchThrowable(() -> service.mistakesForAttempt(20L, 42L));

        assertThat(thrown).isInstanceOf(ApiException.class);
        assertThat(((ApiException) thrown).getStatus()).isEqualTo(404);
        assertThat(((ApiException) thrown).getCode()).isEqualTo(ErrorCodes.NOT_FOUND);
        verify(answers, never()).findByAttempt(anyLong());
    }

    @Test
    void analyticsRequireEnrollment() {
        when(states.load(20L, 1L)).thenThrow(ApiException.forbidden(ErrorCodes.NOT_ENROLLED, "not enrolled"));
        Throwable thrown = catchThrowable(() -> service.analytics(20L, 1L));
        assertThat(((ApiException) thrown).getCode()).isEqualTo(ErrorCodes.NOT_ENROLLED);
    }
}
