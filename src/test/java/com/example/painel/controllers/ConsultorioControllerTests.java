package com.example.painel.controllers;

import com.example.painel.entinty.Consultorio;
import com.example.painel.exceptions.ApiExceptionHandler;
import com.example.painel.repository.ConsultorioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ConsultorioControllerTests {
    private ConsultorioRepository repository;
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        repository = mock(ConsultorioRepository.class);
        ConsultorioController controller = new ConsultorioController();
        ReflectionTestUtils.setField(controller, "repository", repository);
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void consultorioExistenteRetorna200() throws Exception {
        Consultorio consultorio = new Consultorio();
        consultorio.setId(3L);
        when(repository.findById(3L)).thenReturn(Optional.of(consultorio));

        mvc.perform(get("/consultorios/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(3));
    }

    @Test
    void consultorioInexistenteRetorna404ComMensagem() throws Exception {
        when(repository.findById(9L)).thenReturn(Optional.empty());

        mvc.perform(get("/consultorios/9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Consultório não encontrado com o ID: 9"));
    }

    @Test
    void atualizarConsultorioInexistenteRetorna404SemSalvar() throws Exception {
        when(repository.existsById(9L)).thenReturn(false);

        mvc.perform(put("/consultorios/9").contentType(MediaType.APPLICATION_JSON).content("{\"numero\":5}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Consultório não encontrado com o ID: 9"));
        verify(repository, never()).save(any());
    }

    @Test
    void deletarConsultorioInexistenteRetorna404() throws Exception {
        when(repository.existsById(9L)).thenReturn(false);

        mvc.perform(delete("/consultorios/9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.erro").value("Consultório não encontrado com o ID: 9"));
        verify(repository, never()).deleteById(any());
    }

    @Test
    void deletarConsultorioComPacientesVinculadosRetorna409() throws Exception {
        when(repository.existsById(3L)).thenReturn(true);
        doThrow(new DataIntegrityViolationException("fk_paciente_consultorio detalhe interno"))
                .when(repository).deleteById(3L);

        mvc.perform(delete("/consultorios/3"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.erro").value(
                        "Não é possível concluir a operação: o registro está vinculado a outros dados."));
    }
}
