package com.example.painel.exceptions;

import org.springframework.http.HttpStatus;

/** Dados que não passam na regra de negócio (ex.: cor fora do protocolo, período invertido): 400. */
public class DadosInvalidosException extends NegocioException {
    public DadosInvalidosException(String mensagem) {
        super(HttpStatus.BAD_REQUEST, mensagem);
    }
}
