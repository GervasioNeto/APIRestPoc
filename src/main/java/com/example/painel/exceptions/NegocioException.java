package com.example.painel.exceptions;

import org.springframework.http.HttpStatus;

/**
 * Base dos erros previstos da API: cada subclasse define o status e a mensagem vai para o front em
 * { "erro": "..." }. Os services lançam sempre uma subclasse, nunca ResponseStatusException ou RuntimeException.
 */
public abstract class NegocioException extends RuntimeException {
    private final HttpStatus status;

    protected NegocioException(HttpStatus status, String mensagem) {
        super(mensagem);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
