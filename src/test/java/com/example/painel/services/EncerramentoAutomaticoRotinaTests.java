package com.example.painel.services;

import com.example.painel.exceptions.ConflitoDeEtapaException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// BE-09: regras da rotina, sem banco. O caminho completo no banco está em EncerramentoAutomaticoIntegrationTests.
class EncerramentoAutomaticoRotinaTests {

    // 10/12/2026 15:00 UTC = 12:00 em Fortaleza.
    private final Clock relogio = Clock.fixed(Instant.parse("2026-12-10T15:00:00Z"), ZoneId.of("America/Fortaleza"));
    private final PacienteService pacienteService = mock(PacienteService.class);

    @Test
    void procuraQuemChegouAntesDoLimiteEEncerraCadaUmComoDesistencia() {
        when(pacienteService.idsParadosComChegadaAntesDe(any())).thenReturn(List.of(4L, 7L));

        int encerrados = new EncerramentoAutomaticoRotina(pacienteService, relogio, 24).executar();

        assertThat(encerrados).isEqualTo(2);
        verify(pacienteService).idsParadosComChegadaAntesDe(LocalDateTime.of(2026, 12, 9, 12, 0));
        verify(pacienteService).registrarDesistencia(4L);
        verify(pacienteService).registrarDesistencia(7L);
    }

    @Test
    void umPacienteQueFalhaNaoImpedeOsOutros() {
        when(pacienteService.idsParadosComChegadaAntesDe(any())).thenReturn(List.of(1L, 2L, 3L));
        doThrow(new ConflitoDeEtapaException("finalizado agora")).when(pacienteService).registrarDesistencia(1L);
        doThrow(new IllegalStateException("banco")).when(pacienteService).registrarDesistencia(2L);

        int encerrados = new EncerramentoAutomaticoRotina(pacienteService, relogio, 24).executar();

        assertThat(encerrados).isEqualTo(1);
        verify(pacienteService).registrarDesistencia(3L);
    }

    @Test
    void limiteZeroDesligaARotina() {
        int encerrados = new EncerramentoAutomaticoRotina(pacienteService, relogio, 0).executar();

        assertThat(encerrados).isZero();
        verifyNoInteractions(pacienteService);
    }
}
