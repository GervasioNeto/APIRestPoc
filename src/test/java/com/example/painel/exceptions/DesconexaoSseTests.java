package com.example.painel.exceptions;

import com.example.painel.controllers.PainelChamadasController;
import com.example.painel.dto.ChamadaPainelResponse;
import com.example.painel.services.ChamadaPainelService;
import com.example.painel.services.PainelChamadasSseService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-10: a TV do painel que fecha a conexão não é um erro da API. Sobe um Tomcat de verdade (sem banco),
 * porque o MockMvc não passa pela rede nem pelo redespacho assíncrono em que o problema acontece.
 */
@SpringBootTest(classes = DesconexaoSseTests.App.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class DesconexaoSseTests {

    @ImportAutoConfiguration({ServletWebServerFactoryAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class, JacksonAutoConfiguration.class,
            ErrorMvcAutoConfiguration.class})
    @Import({PainelChamadasController.class, PainelChamadasSseService.class, ApiExceptionHandler.class})
    static class App {
    }

    @LocalServerPort int porta;
    @Autowired PainelChamadasSseService sse;
    @MockitoBean ChamadaPainelService chamadaPainelService;

    @Test
    void tvQueDesconectaSaiDaListaSemVirarErro500NoLog(CapturedOutput log) throws Exception {
        try (Socket fica = conectar()) {
            BufferedReader tela = new BufferedReader(new InputStreamReader(fica.getInputStream(), StandardCharsets.UTF_8));

            Socket sai = conectar();
            aguardarConectados(2);
            sai.setSoLinger(true, 0); // fecha com RST, como uma TV desligada
            sai.close();

            for (int i = 0; i < 50 && conectados() > 1; i++) {
                sse.publish(chamada(i));
                Thread.sleep(50);
            }
            Thread.sleep(500); // o redespacho assíncrono do Tomcat acontece em outra thread

            assertThat(conectados()).as("só a TV que ficou continua inscrita").isEqualTo(1);
            assertThat(log.getAll())
                    .doesNotContain("Erro não tratado na API")
                    .doesNotContain("Failure in @ExceptionHandler")
                    .doesNotContain("No converter for");

            sse.publish(chamada(999));
            fica.setSoTimeout(3000);
            String linha;
            do { linha = tela.readLine(); } while (linha != null && !linha.contains("Paciente 999"));
            assertThat(linha).as("a outra TV segue recebendo as chamadas").contains("Paciente 999");
        }
    }

    private Socket conectar() throws Exception {
        Socket socket = new Socket("localhost", porta);
        socket.getOutputStream().write(("GET /painel/chamadas/stream HTTP/1.1\r\nHost: localhost\r\n"
                + "Accept: text/event-stream\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().flush();
        return socket;
    }

    private void aguardarConectados(int esperado) throws InterruptedException {
        for (int i = 0; i < 100 && conectados() < esperado; i++) Thread.sleep(50);
        assertThat(conectados()).isEqualTo(esperado);
    }

    private int conectados() {
        return ((List<?>) ReflectionTestUtils.getField(sse, "emitters")).size();
    }

    private static ChamadaPainelResponse chamada(long id) {
        return new ChamadaPainelResponse(id, id, "Paciente " + id, "doctor", "Consultorio 1", 1L, 1L, "yellow",
                LocalDateTime.now());
    }
}
