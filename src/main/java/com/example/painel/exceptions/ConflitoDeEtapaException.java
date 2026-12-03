package com.example.painel.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Ação que não cabe na etapa em que o paciente está (ex.: rechamar sem consultório): o handler responde 409. */
public class ConflitoDeEtapaException extends ResponseStatusException {
    public ConflitoDeEtapaException(String mensagem) {
        super(HttpStatus.CONFLICT, mensagem);
    }
}
