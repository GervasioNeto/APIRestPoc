package com.example.painel.controllers;

import com.example.painel.dto.IndicadoresResponse;
import com.example.painel.services.IndicadorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class IndicadorControllerTests {
    IndicadorService service;
    MockMvc mvc;
    String inicio = "2026-09-01T00:00:00";
    String fim = "2026-09-09T23:59:59";
    @BeforeEach void setup() {
        service = mock(IndicadorService.class);
        mvc = MockMvcBuilders.standaloneSetup(new IndicadorController(service))
                .setControllerAdvice(new com.example.painel.exceptions.ApiExceptionHandler()).build();
    }
    @Test void consultaValida() throws Exception {
        when(service.consultarIndicadores(any(), any(), any())).thenReturn(new IndicadoresResponse(
                4, 3, 2, new BigDecimal("75.00"), new BigDecimal("50.00"), 2.0, 57.5, 62.5,
                Map.of(com.example.painel.enums.Risco.LARANJA, 3L),
                1, Map.of(com.example.painel.enums.TipoStatus.AGUARDANDO_CONSULTA, 1L), 5,
                Map.of(com.example.painel.enums.Risco.LARANJA, 5L),
                Map.of(com.example.painel.enums.Risco.LARANJA, 2L), List.of(
                        new IndicadoresResponse.Detalhamento(com.example.painel.enums.Risco.LARANJA,
                                com.example.painel.enums.TipoAtendimento.CLINICO, 12.5,
                                2, 1, new BigDecimal("50.00"))),
                Map.of(com.example.painel.enums.ComportamentoSuicida.IDEACAO, 1L), 1));
        mvc.perform(get("/indicadores").param("inicio", inicio).param("fim", fim))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cadastrados").value(4))
                .andExpect(jsonPath("$.percentualClassificados").value(75.0))
                .andExpect(jsonPath("$.tempoMedioAcolhimentoMinutos").value(2.0))
                .andExpect(jsonPath("$.tempoMedioClassificacaoAteMedicoMinutos").value(57.5))
                .andExpect(jsonPath("$.tempoMedioEntradaAteMedicoMinutos").value(62.5))
                .andExpect(jsonPath("$.contagensPorRisco.LARANJA").value(3))
                .andExpect(jsonPath("$.totalDesistencias").value(1))
                .andExpect(jsonPath("$.desistenciasPorEtapa.AGUARDANDO_CONSULTA").value(1))
                .andExpect(jsonPath("$.totalRechamadas").value(5))
                .andExpect(jsonPath("$.rechamadasPorRisco.LARANJA").value(5))
                .andExpect(jsonPath("$.pacientesRechamadosPorRisco.LARANJA").value(2))
                .andExpect(jsonPath("$.porRiscoETipo[0].risco").value("LARANJA"))
                .andExpect(jsonPath("$.porRiscoETipo[0].tipo").value("CLINICO"))
                .andExpect(jsonPath("$.porRiscoETipo[0].tempoMedioEsperaMinutos").value(12.5))
                .andExpect(jsonPath("$.porRiscoETipo[0].percentualForaDoPrazo").value(50.0))
                .andExpect(jsonPath("$.comportamentoSuicida.IDEACAO").value(1))
                .andExpect(jsonPath("$.atendidosSemAvaliacaoSuicida").value(1));
        verify(service).consultarIndicadores(java.time.LocalDateTime.parse(inicio), java.time.LocalDateTime.parse(fim), com.example.painel.enums.EscopoIndicadores.GERAL);
    }
    @Test void parametrosInvalidos() throws Exception {
        mvc.perform(get("/indicadores")).andExpect(status().isBadRequest());
        mvc.perform(get("/indicadores").param("inicio", inicio)).andExpect(status().isBadRequest());
        mvc.perform(get("/indicadores").param("fim", fim)).andExpect(status().isBadRequest());
        mvc.perform(get("/indicadores").param("inicio", "invalido").param("fim", fim)).andExpect(status().isBadRequest());
        mvc.perform(get("/indicadores").param("inicio", inicio).param("fim", "2026-02-30T00:00:00")).andExpect(status().isBadRequest());
        mvc.perform(get("/indicadores").param("inicio", inicio).param("fim", fim).param("escopo", "OUTRO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Valor inválido para o parâmetro escopo: OUTRO"));
        mvc.perform(get("/indicadores").param("fim", fim))
                .andExpect(jsonPath("$.erro").value("Parâmetro obrigatório ausente: inicio"));
        verifyNoInteractions(service);
    }
    @Test void periodoInvertido() throws Exception {
        when(service.consultarIndicadores(any(), any(), any())).thenThrow(new IndicadorService.PeriodoInvalidoException());
        mvc.perform(get("/indicadores").param("inicio", fim).param("fim", inicio)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("inicio e fim são obrigatórios; inicio deve ser menor ou igual a fim"));
    }
    @Test void periodoVazioEDatasIguais() throws Exception {
        when(service.consultarIndicadores(any(), any(), any())).thenReturn(new IndicadoresResponse(
                0, 0, 0, BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, Map.of(), 0, Map.of(), 0, Map.of(), Map.of(), List.of(
                        new IndicadoresResponse.Detalhamento(com.example.painel.enums.Risco.VERMELHO,
                                com.example.painel.enums.TipoAtendimento.CLINICO, null,
                                0, 0, BigDecimal.ZERO)), Map.of(), 0));
        mvc.perform(get("/indicadores").param("inicio", inicio).param("fim", inicio))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cadastrados").value(0))
                .andExpect(jsonPath("$.percentualAtendidos").value(0))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tempoMedioAcolhimentoMinutos\":null")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tempoMedioClassificacaoAteMedicoMinutos\":null")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tempoMedioEntradaAteMedicoMinutos\":null")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"tempoMedioEsperaMinutos\":null")));
    }
    @Test void falhaDeBancoVira500SemDetalheInterno() throws Exception {
        when(service.consultarIndicadores(any(), any(), any()))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("senha do banco: segredo"));
        mvc.perform(get("/indicadores").param("inicio", inicio).param("fim", fim))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.erro").value("Erro interno no servidor. Tente novamente em instantes."))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("segredo"))));
    }
}
