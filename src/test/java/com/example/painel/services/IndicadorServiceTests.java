package com.example.painel.services;

import com.example.painel.enums.Risco;
import com.example.painel.enums.TipoStatus;
import com.example.painel.repository.IndicadorRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IndicadorServiceTests {
    @Test void validaAntesDeConsultar() {
        var repository = mock(IndicadorRepository.class);
        var service = new IndicadorService(repository);
        var agora = LocalDateTime.now();
        assertThatThrownBy(() -> service.consultarIndicadores(null, agora)).isInstanceOf(IndicadorService.PeriodoInvalidoException.class);
        assertThatThrownBy(() -> service.consultarIndicadores(agora, null)).isInstanceOf(IndicadorService.PeriodoInvalidoException.class);
        assertThatThrownBy(() -> service.consultarIndicadores(agora, agora.minusSeconds(1))).isInstanceOf(IndicadorService.PeriodoInvalidoException.class);
        assertThatThrownBy(() -> service.consultarIndicadores(agora, agora, null))
                .isInstanceOf(com.example.painel.exceptions.DadosInvalidosException.class).hasMessage("escopo é obrigatório");
        verifyNoInteractions(repository);
    }
    @Test void agregacoesNulasEPercentuaisDecimais() {
        var repository = mock(IndicadorRepository.class);
        var service = new IndicadorService(repository);
        var inicio = LocalDateTime.of(2026, 9, 1, 0, 0);
        when(repository.countCadastrados(inicio, inicio, false)).thenReturn(3L);
        when(repository.countClassificados(inicio, inicio, false)).thenReturn(1L);
        when(repository.countAtendidos(inicio, inicio, false)).thenReturn(2L);
        when(repository.totalRechamadas(inicio, inicio, false)).thenReturn(5L);
        var contagem = mock(IndicadorRepository.RiscoContagem.class);
        when(contagem.getTotal()).thenReturn(null);
        when(contagem.getRisco()).thenReturn(com.example.painel.enums.Risco.VERMELHO);
        when(repository.contarPorRisco(inicio, inicio, false)).thenReturn(java.util.List.of(contagem));
        var rechamados = mock(IndicadorRepository.RiscoContagem.class);
        when(rechamados.getTotal()).thenReturn(2L);
        when(rechamados.getRisco()).thenReturn(com.example.painel.enums.Risco.LARANJA);
        when(repository.contarPacientesRechamadosPorRisco(inicio, inicio, false)).thenReturn(java.util.List.of(rechamados));
        var media = mock(IndicadorRepository.TempoMedioPorRiscoTipo.class);
        when(media.getTempoMedioMinutos()).thenReturn(null);
        when(media.getRisco()).thenReturn("VERMELHO");
        when(media.getTipo()).thenReturn("CLINICO");
        when(repository.tempoMedioEsperaPorRiscoETipo(inicio, inicio, false)).thenReturn(java.util.List.of(media));
        var protocolo = mock(IndicadorRepository.ForaDoProtocoloPorRiscoTipo.class);
        when(protocolo.getTotal()).thenReturn(null);
        when(protocolo.getForaDoPrazo()).thenReturn(null);
        when(protocolo.getRisco()).thenReturn("VERMELHO");
        when(protocolo.getTipo()).thenReturn("CLINICO");
        when(repository.contarForaDoProtocoloPorRiscoETipo(inicio, inicio, false)).thenReturn(java.util.List.of(protocolo));
        var r = service.consultarIndicadores(inicio, inicio);
        assertThat(r.percentualClassificados()).isEqualByComparingTo("33.33");
        assertThat(r.percentualAtendidos()).isEqualByComparingTo("66.67");
        assertThat(r.contagensPorRisco().get(com.example.painel.enums.Risco.VERMELHO)).isZero();
        assertThat(r.totalRechamadas()).isEqualTo(5L);
        assertThat(r.pacientesRechamadosPorRisco())
                .containsEntry(com.example.painel.enums.Risco.LARANJA, 2L)
                .containsEntry(com.example.painel.enums.Risco.VERMELHO, 0L);
        assertThat(r.porRiscoETipo()).allSatisfy(g -> {
            assertThat(g.tempoMedioEsperaMinutos()).isNull();
            assertThat(g.totalComProtocolo()).isZero();
            assertThat(g.foraDoPrazo()).isZero();
            assertThat(g.percentualForaDoPrazo()).isZero();
        });
        when(protocolo.getTotal()).thenReturn(3L);
        when(protocolo.getForaDoPrazo()).thenReturn(1L);
        assertThat(service.consultarIndicadores(inicio, inicio).porRiscoETipo().getFirst()
                .percentualForaDoPrazo()).isEqualByComparingTo("33.33");
    }

    @Test void comportamentoSuicidaTrazAsTresOpcoesESeparaQuemNaoTemAvaliacao() {
        var repository = mock(IndicadorRepository.class);
        var service = new IndicadorService(repository);
        var inicio = LocalDateTime.of(2026, 9, 1, 0, 0);
        var tentativa = mock(IndicadorRepository.ComportamentoSuicidaContagem.class);
        when(tentativa.getComportamento()).thenReturn(com.example.painel.enums.ComportamentoSuicida.TENTATIVA);
        when(tentativa.getTotal()).thenReturn(2L);
        var semAvaliacao = mock(IndicadorRepository.ComportamentoSuicidaContagem.class);
        when(semAvaliacao.getComportamento()).thenReturn(null);
        when(semAvaliacao.getTotal()).thenReturn(3L);
        when(repository.contarComportamentoSuicida(inicio, inicio, true)).thenReturn(java.util.List.of(tentativa, semAvaliacao));

        var r = service.consultarIndicadores(inicio, inicio, com.example.painel.enums.EscopoIndicadores.SAMU);

        assertThat(r.comportamentoSuicida())
                .containsEntry(com.example.painel.enums.ComportamentoSuicida.TENTATIVA, 2L)
                .containsEntry(com.example.painel.enums.ComportamentoSuicida.IDEACAO, 0L)
                .containsEntry(com.example.painel.enums.ComportamentoSuicida.NENHUM, 0L);
        assertThat(r.atendidosSemAvaliacaoSuicida()).isEqualTo(3L);
    }

    @Test void semDenominadorRetornaZero() {
        var service = new IndicadorService(mock(IndicadorRepository.class));
        var agora = LocalDateTime.now();
        var r = service.consultarIndicadores(agora, agora);
        assertThat(r.percentualClassificados()).isZero();
        assertThat(r.percentualAtendidos()).isZero();
        assertThat(r.tempoMedioAcolhimentoMinutos()).isNull();
        assertThat(r.tempoMedioClassificacaoAteMedicoMinutos()).isNull();
        assertThat(r.tempoMedioEntradaAteMedicoMinutos()).isNull();
        assertThat(r.totalRechamadas()).isZero();
        assertThat(r.rechamadasPorRisco().values()).allMatch(v -> v == 0);
        assertThat(r.comportamentoSuicida()).hasSize(3).allSatisfy((opcao, total) -> assertThat(total).isZero());
        assertThat(r.atendidosSemAvaliacaoSuicida()).isZero();
        assertThat(r.pacientesRechamadosPorRisco().values()).allMatch(v -> v == 0);
        assertThat(r.totalDesistencias()).isZero();
        assertThat(r.desistenciasPorEtapa()).containsOnlyKeys(TipoStatus.AGUARDANDO_TRIAGEM,
                TipoStatus.CHAMADO, TipoStatus.AGUARDANDO_CONSULTA).allSatisfy((etapa, total) -> assertThat(total).isZero());
    }

    @Test void agrupaDesistenciasPorEtapaESomaRechamadasPorRisco() {
        var repository = mock(IndicadorRepository.class);
        var service = new IndicadorService(repository);
        var inicio = LocalDateTime.of(2026, 9, 1, 0, 0);
        var antesDaTriagem = etapa(TipoStatus.AGUARDANDO_TRIAGEM, 2L);
        var aguardandoMedico = etapa(TipoStatus.AGUARDANDO_CONSULTA, 1L);
        var semEtapa = etapa(null, 1L);
        when(repository.contarDesistenciasPorEtapa(inicio, inicio, false))
                .thenReturn(java.util.List.of(antesDaTriagem, aguardandoMedico, semEtapa));
        var vermelho = mock(IndicadorRepository.RiscoContagem.class);
        when(vermelho.getRisco()).thenReturn(Risco.VERMELHO);
        when(vermelho.getTotal()).thenReturn(4L);
        when(repository.somarRechamadasPorRisco(inicio, inicio, false)).thenReturn(java.util.List.of(vermelho));
        var r = service.consultarIndicadores(inicio, inicio);
        // Registro sem etapa entra no total, mas não em nenhuma etapa.
        assertThat(r.totalDesistencias()).isEqualTo(4);
        assertThat(r.desistenciasPorEtapa()).containsEntry(TipoStatus.AGUARDANDO_TRIAGEM, 2L)
                .containsEntry(TipoStatus.CHAMADO, 0L).containsEntry(TipoStatus.AGUARDANDO_CONSULTA, 1L);
        assertThat(r.rechamadasPorRisco()).containsEntry(Risco.VERMELHO, 4L).containsEntry(Risco.LARANJA, 0L);
    }

    private static IndicadorRepository.EtapaContagem etapa(TipoStatus etapa, Long total) {
        var contagem = mock(IndicadorRepository.EtapaContagem.class);
        when(contagem.getEtapa()).thenReturn(etapa);
        when(contagem.getTotal()).thenReturn(total);
        return contagem;
    }

    @Test void repassaTemposMediosDoEscopo() {
        var repository = mock(IndicadorRepository.class);
        var service = new IndicadorService(repository);
        var inicio = LocalDateTime.of(2026, 9, 1, 0, 0);
        var tempos = mock(IndicadorRepository.TemposMedios.class);
        when(tempos.getAcolhimentoMinutos()).thenReturn(4.0);
        when(tempos.getClassificacaoAteMedicoMinutos()).thenReturn(null);
        when(tempos.getEntradaAteMedicoMinutos()).thenReturn(17.5);
        when(repository.temposMedios(inicio, inicio, true)).thenReturn(tempos);
        var r = service.consultarIndicadores(inicio, inicio, com.example.painel.enums.EscopoIndicadores.SAMU);
        assertThat(r.tempoMedioAcolhimentoMinutos()).isEqualTo(4.0);
        assertThat(r.tempoMedioClassificacaoAteMedicoMinutos()).isNull();
        assertThat(r.tempoMedioEntradaAteMedicoMinutos()).isEqualTo(17.5);
    }
}
