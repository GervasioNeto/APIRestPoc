package com.example.painel.exceptions;

import com.example.painel.services.IndicadorService;
import com.fasterxml.jackson.databind.JsonMappingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * Toda resposta de erro da API sai como { "erro": "<mensagem em português>" }:
 * 404 recurso não encontrado, 400 dados inválidos, 409 conflito de etapa (ou restrição do banco) e
 * 500 com mensagem genérica (o detalhe fica só no log).
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    static final String ERRO_INTERNO = "Erro interno no servidor. Tente novamente em instantes.";
    static final String VINCULADO_A_OUTROS_DADOS =
            "Não é possível concluir a operação: o registro está vinculado a outros dados.";

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public ResponseEntity<Map<String, String>> naoEncontrado(RecursoNaoEncontradoException ex) {
        return erro(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(ConflitoDeEtapaException.class)
    public ResponseEntity<Map<String, String>> conflito(ConflitoDeEtapaException ex) {
        return erro(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Restrição do banco (ex.: excluir consultório com pacientes vinculados). O detalhe do SQL fica só no log.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> integridade(DataIntegrityViolationException ex) {
        log.warn("Violação de integridade: {}", ex.getMostSpecificCause().getMessage());
        return erro(HttpStatus.CONFLICT, VINCULADO_A_OUTROS_DADOS);
    }

    @ExceptionHandler(IndicadorService.PeriodoInvalidoException.class)
    public ResponseEntity<Map<String, String>> periodoInvalido(IndicadorService.PeriodoInvalidoException ex) {
        return erro(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    // 400/409 que o service já lança com motivo em português.
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> comStatus(ResponseStatusException ex) {
        String motivo = ex.getReason() != null ? ex.getReason() : mensagemPadrao(ex.getStatusCode());
        return erro(ex.getStatusCode(), ex.getStatusCode().is5xxServerError() ? ERRO_INTERNO : motivo);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> validacao(MethodArgumentNotValidException ex) {
        String mensagem = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getDefaultMessage() != null ? e.getDefaultMessage() : "Campo inválido: " + e.getField())
                .distinct()
                .collect(Collectors.joining("; "));
        return erro(HttpStatus.BAD_REQUEST, mensagem.isEmpty() ? "Dados inválidos." : mensagem);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Map<String, String>> parametroAusente(MissingServletRequestParameterException ex) {
        return erro(HttpStatus.BAD_REQUEST, "Parâmetro obrigatório ausente: " + ex.getParameterName());
    }

    // Data mal formada, número inválido ou enum inexistente na URL (ex.: escopo=OUTRO).
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> parametroInvalido(MethodArgumentTypeMismatchException ex) {
        return erro(HttpStatus.BAD_REQUEST, "Valor inválido para o parâmetro " + ex.getName() + ": " + ex.getValue());
    }

    // JSON mal formado ou enum inexistente no corpo (ex.: "comportamentoSuicida": "TALVEZ").
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> corpoInvalido(HttpMessageNotReadableException ex) {
        if (ex.getCause() instanceof JsonMappingException mapeamento && !mapeamento.getPath().isEmpty()) {
            String campo = mapeamento.getPath().stream()
                    .map(r -> r.getFieldName() != null ? r.getFieldName() : "[" + r.getIndex() + "]")
                    .collect(Collectors.joining("."));
            return erro(HttpStatus.BAD_REQUEST, "Valor inválido para o campo " + campo);
        }
        return erro(HttpStatus.BAD_REQUEST, "Corpo da requisição inválido.");
    }

    // Demais erros do próprio Spring (rota inexistente, método não permitido...) mantêm o status deles;
    // qualquer outra coisa é 500 sem detalhe interno.
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> inesperado(Exception ex) {
        if (ex instanceof ErrorResponse resposta && !resposta.getStatusCode().is5xxServerError()) {
            return erro(resposta.getStatusCode(), mensagemPadrao(resposta.getStatusCode()));
        }
        log.error("Erro não tratado na API", ex);
        return erro(HttpStatus.INTERNAL_SERVER_ERROR, ERRO_INTERNO);
    }

    private static String mensagemPadrao(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "Requisição inválida.";
            case 404 -> "Recurso não encontrado.";
            case 405 -> "Método não permitido para este endereço.";
            case 409 -> "A operação conflita com a etapa atual do paciente.";
            case 415 -> "Tipo de conteúdo não suportado.";
            default -> status.is5xxServerError() ? ERRO_INTERNO : "Não foi possível concluir a operação.";
        };
    }

    private static ResponseEntity<Map<String, String>> erro(HttpStatusCode status, String mensagem) {
        return ResponseEntity.status(status).body(Map.of("erro", mensagem));
    }
}
