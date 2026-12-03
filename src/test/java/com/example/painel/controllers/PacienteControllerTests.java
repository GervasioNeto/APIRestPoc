package com.example.painel.controllers;

import com.example.painel.dto.HistoricoChamadaResponse;
import com.example.painel.entinty.Paciente;
import com.example.painel.entinty.ProtocoloTempo;
import com.example.painel.enums.ComportamentoSuicida;
import com.example.painel.enums.Risco;
import com.example.painel.enums.TipoAtendimento;
import com.example.painel.enums.TipoStatus;
import com.example.painel.repository.PacienteRepository;
import com.example.painel.repository.ProtocoloTempoRepository;
import com.example.painel.services.ChamadaPainelService;
import com.example.painel.services.PacienteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PacienteControllerTests {
    private PacienteRepository repository;
    private ChamadaPainelService painel;
    private ProtocoloTempoRepository protocoloTempoRepository;
    private MockMvc mvc;
    private Paciente paciente;
    private PacienteService service;

    @BeforeEach
    void setup() {
        repository = mock(PacienteRepository.class);
        painel = mock(ChamadaPainelService.class);
        protocoloTempoRepository = mock(ProtocoloTempoRepository.class);
        service = new PacienteService();
        ReflectionTestUtils.setField(service, "pacienteRepository", repository);
        ReflectionTestUtils.setField(service, "chamadaPainelService", painel);
        ReflectionTestUtils.setField(service, "protocoloTempoRepository", protocoloTempoRepository);
        PacienteController controller = new PacienteController();
        ReflectionTestUtils.setField(controller, "pacienteService", service);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new com.example.painel.exceptions.ApiExceptionHandler()).build();
        paciente = new Paciente();
        paciente.setId(1L);
        paciente.setStatus(TipoStatus.CHAMADO);
        paciente.setChamadaTriagemAt(LocalDateTime.of(2026, 9, 29, 10, 0));
        when(repository.findById(1L)).thenReturn(Optional.of(paciente));
        when(repository.save(paciente)).thenReturn(paciente);
    }

    @Test
    void duasRechamadasRetornam200EContadoresUmEDois() throws Exception {
        for (int count = 1; count <= 2; count++) {
            mvc.perform(put("/pacientes/1/rechamar-triagem"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(1))
                    .andExpect(jsonPath("$.status").value("CHAMADO"))
                    .andExpect(jsonPath("$.rechamadasTriagemCount").value(count))
                    .andExpect(jsonPath("$.rechamadasConsultorioCount").value(0));
        }
        verify(repository, times(2)).save(paciente);
        verify(painel, times(2)).registrarChamadaTriagem(paciente);
    }

    @Test
    void semChamadaInicialRetorna409SemSalvarOuPublicar() throws Exception {
        paciente.setChamadaTriagemAt(null);
        mvc.perform(put("/pacientes/1/rechamar-triagem"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value("Paciente não está aguardando triagem após chamada"));
        verify(repository, never()).save(any());
        verifyNoInteractions(painel);
    }

    @Test
    void pacienteFinalizadoRetorna409SemSalvarOuPublicar() throws Exception {
        paciente.setStatus(TipoStatus.FINALIZADO);
        mvc.perform(put("/pacientes/1/rechamar-triagem"))
                .andExpect(status().isConflict());
        verify(repository, never()).save(any());
        verifyNoInteractions(painel);
    }

    @Test
    void historicoDeChamadasRetornaTriagemEConsultorioEmOrdemCronologica() throws Exception {
        when(repository.existsById(1L)).thenReturn(true);
        when(painel.listarHistoricoDoPaciente(1L)).thenReturn(List.of(
                new HistoricoChamadaResponse("TRIAGEM", "Triagem", LocalDateTime.of(2026, 9, 29, 10, 0)),
                new HistoricoChamadaResponse("CONSULTORIO", "Consultorio 2", LocalDateTime.of(2026, 9, 29, 10, 20)),
                new HistoricoChamadaResponse("CONSULTORIO", "Consultorio 2", LocalDateTime.of(2026, 9, 29, 10, 25)),
                new HistoricoChamadaResponse("CONSULTORIO", "Consultorio 2", LocalDateTime.of(2026, 9, 29, 10, 30))));

        mvc.perform(get("/pacientes/1/chamadas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].tipo").value("TRIAGEM"))
                .andExpect(jsonPath("$[0].destino").value("Triagem"))
                .andExpect(jsonPath("$[0].criadaEm").exists())
                .andExpect(jsonPath("$[1].tipo").value("CONSULTORIO"))
                .andExpect(jsonPath("$[3].destino").value("Consultorio 2"))
                .andExpect(jsonPath("$[0].nomePaciente").doesNotExist());
        verify(painel).listarHistoricoDoPaciente(1L);
    }

    @Test
    void historicoDePacienteInexistenteRetorna404() throws Exception {
        when(repository.existsById(99L)).thenReturn(false);

        mvc.perform(get("/pacientes/99/chamadas"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Paciente não encontrado com o ID: 99"));
        verifyNoInteractions(painel);
    }

    @Test
    void filaMedicaRetornaPrazoAtendimentoOuNullSemProtocolo() throws Exception {
        Paciente laranja = new Paciente();
        laranja.setId(2L);
        laranja.setRisco(Risco.LARANJA);
        laranja.setTipo(TipoAtendimento.CLINICO);
        laranja.setClassifiedAt(LocalDateTime.of(2026, 9, 29, 10, 0));
        Paciente verde = new Paciente();
        verde.setId(3L);
        verde.setRisco(Risco.VERDE);
        verde.setTipo(TipoAtendimento.CLINICO);
        verde.setClassifiedAt(LocalDateTime.of(2026, 9, 29, 10, 0));
        ProtocoloTempo protocolo = new ProtocoloTempo();
        protocolo.setRisco(Risco.LARANJA);
        protocolo.setTipo(TipoAtendimento.CLINICO);
        protocolo.setTempoMaximoMinutos(10);
        when(repository.buscarFilaDeEsperaOrdenada()).thenReturn(List.of(laranja, verde));
        when(protocoloTempoRepository.findAll()).thenReturn(List.of(protocolo));

        mvc.perform(get("/pacientes/aguardando-medico"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(2))
                // standaloneSetup usa o ObjectMapper padrão (LocalDateTime como array); na aplicação sai em ISO
                .andExpect(jsonPath("$[0].prazoAtendimentoAt").value(org.hamcrest.Matchers.contains(2026, 9, 29, 10, 10)))
                .andExpect(jsonPath("$[1].id").value(3))
                .andExpect(jsonPath("$[1]").value(org.hamcrest.Matchers.hasKey("prazoAtendimentoAt")))
                .andExpect(jsonPath("$[1].prazoAtendimentoAt").value(org.hamcrest.Matchers.nullValue()));
        verify(protocoloTempoRepository, times(1)).findAll();
    }

    @Test
    void finalizarComAvaliacaoDeSuicidioRetorna204EGravaAAvaliacao() throws Exception {
        emConsulta();
        mvc.perform(put("/pacientes/1/finalizar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"TENTATIVA\"}"))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(paciente.getComportamentoSuicida()).isEqualTo(ComportamentoSuicida.TENTATIVA);
        org.assertj.core.api.Assertions.assertThat(paciente.getStatus()).isEqualTo(TipoStatus.FINALIZADO);
        verify(repository).save(paciente);
    }

    @Test
    void finalizarSemAvaliacaoDeSuicidioRetorna400ENaoGravaNada() throws Exception {
        mvc.perform(put("/pacientes/1/finalizar"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/pacientes/1/finalizar").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/pacientes/1/finalizar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"TALVEZ\"}"))
                .andExpect(status().isBadRequest());

        verify(repository, never()).save(any());
        verifyNoInteractions(painel);
    }

    @Test
    void finalizarComReclassificacaoGravaACorDoMedicoComoFinal() throws Exception {
        emConsulta();
        paciente.setRisco(Risco.LARANJA);
        paciente.setTipo(TipoAtendimento.CLINICO);
        ProtocoloTempo vermelhoClinico = new ProtocoloTempo();
        vermelhoClinico.setRisco(Risco.VERMELHO);
        vermelhoClinico.setTipo(TipoAtendimento.CLINICO);
        vermelhoClinico.setTempoMaximoMinutos(0);
        when(protocoloTempoRepository.findByRiscoAndTipo(Risco.VERMELHO, TipoAtendimento.CLINICO))
                .thenReturn(Optional.of(vermelhoClinico));

        mvc.perform(put("/pacientes/1/finalizar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"NENHUM\",\"riscoReclassificado\":\"VERMELHO\"}"))
                .andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(paciente.getRisco()).isEqualTo(Risco.VERMELHO);
        org.assertj.core.api.Assertions.assertThat(paciente.getRiscoTriagem()).isEqualTo(Risco.LARANJA);
    }

    @Test
    void finalizarDuasVezesRetorna409ComAMensagemENaoGravaNada() throws Exception {
        paciente.setStatus(TipoStatus.FINALIZADO);

        mvc.perform(put("/pacientes/1/finalizar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"NENHUM\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value(
                        "Não é possível finalizar o atendimento: o paciente está com o atendimento finalizado. Atualize a tela."));

        verify(repository, never()).save(any());
        verifyNoInteractions(painel);
    }

    private void emConsulta() {
        paciente.setStatus(TipoStatus.CHAMADO);
        paciente.setConsultorio(new com.example.painel.entinty.Consultorio());
    }

    @Test
    void finalizarComCorInexistenteRetorna400() throws Exception {
        mvc.perform(put("/pacientes/1/finalizar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"NENHUM\",\"riscoReclassificado\":\"ROXO\"}"))
                .andExpect(status().isBadRequest());

        verify(repository, never()).save(any());
    }

    @Test
    void anotacaoDaTriagemAcimaDe255CaracteresRetorna400ENaoGrava() throws Exception {
        String longa = "a".repeat(Paciente.TRIAGE_NOTES_MAX_LENGTH + 1);

        mvc.perform(put("/pacientes/1/classificar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"risco\":\"VERDE\",\"tipo\":\"PSIQUIATRICO\",\"triageNotes\":\"" + longa + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/pacientes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nome\":\"Maria\",\"triageNotes\":\"" + longa + "\"}"))
                .andExpect(status().isBadRequest());

        verify(repository, never()).save(any());
    }

    @Test
    void anotacaoDaTriagemNoLimiteDe255CaracteresEAceita() throws Exception {
        String noLimite = "a".repeat(Paciente.TRIAGE_NOTES_MAX_LENGTH);

        mvc.perform(put("/pacientes/1/classificar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"risco\":\"VERDE\",\"tipo\":\"PSIQUIATRICO\",\"triageNotes\":\"" + noLimite + "\"}"))
                .andExpect(status().isOk());

        org.assertj.core.api.Assertions.assertThat(paciente.getTriageNotes()).hasSize(Paciente.TRIAGE_NOTES_MAX_LENGTH);
    }

    // ---- BE-08: toda resposta de erro sai como { "erro": "..." } com o status certo ----

    @Test
    void pacienteInexistenteRetorna404ComMensagem() throws Exception {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        mvc.perform(put("/pacientes/99/chamar-triagem"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Paciente não encontrado com o ID: 99"));
    }

    @Test
    void consultorioInexistenteRetorna404ComMensagem() throws Exception {
        var consultorios = mock(com.example.painel.repository.ConsultorioRepository.class);
        when(consultorios.findById(7L)).thenReturn(Optional.empty());
        ReflectionTestUtils.setField(service, "consultorioRepository", consultorios);

        mvc.perform(put("/pacientes/1/chamar").param("consultorioId", "7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Consultório não encontrado com o ID: 7"));
    }

    @Test
    void rechamarSemConsultorioRetorna409ComMensagem() throws Exception {
        mvc.perform(put("/pacientes/1/rechamar"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value(
                        "Não é possível rechamar ao consultório: o paciente está chamado para o acolhimento. Atualize a tela."));
        verifyNoInteractions(painel);
    }

    @Test
    void parametroObrigatorioAusenteRetorna400() throws Exception {
        mvc.perform(put("/pacientes/1/chamar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Parâmetro obrigatório ausente: consultorioId"));
    }

    @Test
    void idQueNaoENumeroRetorna400() throws Exception {
        mvc.perform(put("/pacientes/abc/chamar-triagem"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Valor inválido para o parâmetro id: abc"));
    }

    @Test
    void enumInexistenteNoCorpoRetorna400ComOCampo() throws Exception {
        mvc.perform(put("/pacientes/1/finalizar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"comportamentoSuicida\":\"TALVEZ\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("Valor inválido para o campo comportamentoSuicida"));
        verify(repository, never()).save(any());
    }

    @Test
    void validacaoDoCorpoRetorna400ComAMensagemDoCampo() throws Exception {
        mvc.perform(put("/pacientes/1/finalizar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("comportamentoSuicida é obrigatório para finalizar a consulta"));
    }

    @Test
    void erroInesperadoRetorna500GenericoSemDetalheInterno() throws Exception {
        when(repository.findAll()).thenThrow(new IllegalStateException("conexão jdbc:postgresql://segredo"));

        mvc.perform(get("/pacientes"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.erro").value("Erro interno no servidor. Tente novamente em instantes."))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("segredo"))));
    }
}
