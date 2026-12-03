package com.example.painel.exceptions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.DispatcherServletAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.ServletWebServerFactoryAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcAutoConfiguration;
import org.springframework.boot.autoconfigure.web.servlet.error.ErrorMvcAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-10: erros que o MockMvc standalone não reproduz (405, rota inexistente) e os 5xx, num Tomcat de verdade
 * e sem banco. Todos saem só com { "erro": "..." }, com o status certo e sem detalhe interno.
 */
@SpringBootTest(classes = RespostasDeErroTests.App.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class RespostasDeErroTests {

    private static final String ERRO_INTERNO = "Erro interno no servidor. Tente novamente em instantes.";

    @ImportAutoConfiguration({ServletWebServerFactoryAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class,
            ErrorMvcAutoConfiguration.class})
    @Import({ControllerComFalhas.class, ApiExceptionHandler.class})
    static class App {
    }

    @RestController
    static class ControllerComFalhas {
        @GetMapping("/falha/{tipo}")
        String falhar(@PathVariable String tipo) {
            throw switch (tipo) {
                case "status-500" -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "segredo");
                case "status-503" -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "segredo");
                case "spring-503" -> new ErrorResponseException(HttpStatus.SERVICE_UNAVAILABLE, new IllegalStateException("segredo"));
                case "nao-encontrado" -> new RecursoNaoEncontradoException("Paciente não encontrado com o ID: 9");
                default -> new IllegalStateException("segredo");
            };
        }

        @PostMapping(value = "/corpo", consumes = MediaType.APPLICATION_JSON_VALUE)
        String corpo(@RequestBody Map<String, String> corpo) {
            return "ok";
        }
    }

    @Autowired TestRestTemplate http;

    @Test
    void metodoNaoPermitidoRetorna405() {
        ResponseEntity<Map> resposta = http.exchange("/falha/x", HttpMethod.DELETE, null, Map.class);

        verificar(resposta, 405, "Método não permitido para este endereço.");
    }

    @Test
    void rotaInexistenteRetorna404() {
        verificar(http.getForEntity("/rota-que-nao-existe", Map.class), 404, "Recurso não encontrado.");
    }

    @Test
    void tipoDeConteudoNaoSuportadoRetorna415() {
        var pedido = RequestEntity.post("/corpo").contentType(MediaType.TEXT_PLAIN).body("oi");

        verificar(http.exchange(pedido, Map.class), 415, "Tipo de conteúdo não suportado.");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"status-500, 500", "status-503, 503", "spring-503, 503", "inesperada, 500"})
    void erro5xxMantemOStatusEscondeODetalheERegistraNoLog(String tipo, int status, CapturedOutput log) {
        ResponseEntity<Map> resposta = http.getForEntity("/falha/" + tipo, Map.class);

        verificar(resposta, status, ERRO_INTERNO);
        assertThat(log.getAll()).as("o detalhe fica no log, para dar para investigar").contains("segredo");
    }

    // O EventSource do painel pede text/event-stream; o erro continua saindo em JSON.
    @Test
    void erroSaiEmJsonMesmoParaQuemPedeEventStream() {
        var pedido = RequestEntity.get("/falha/nao-encontrado").accept(MediaType.TEXT_EVENT_STREAM).build();

        verificar(http.exchange(pedido, Map.class), 404, "Paciente não encontrado com o ID: 9");
    }

    private static void verificar(ResponseEntity<Map> resposta, int status, String mensagem) {
        assertThat(resposta.getStatusCode().value()).isEqualTo(status);
        assertThat(resposta.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(resposta.getBody()).isEqualTo(Map.of("erro", mensagem));
    }
}
