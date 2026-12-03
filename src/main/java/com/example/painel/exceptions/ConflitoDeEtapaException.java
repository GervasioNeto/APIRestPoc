package com.example.painel.exceptions;

import org.springframework.http.HttpStatus;

/** Ação que não cabe na etapa em que o paciente está (ex.: rechamar sem consultório): 409. */
public class ConflitoDeEtapaException extends NegocioException {
    public ConflitoDeEtapaException(String mensagem) {
        super(HttpStatus.CONFLICT, mensagem);
    }
}
