package com.example.painel.exceptions;

/** Ação que não cabe na etapa em que o paciente está (ex.: rechamar sem consultório): o handler responde 409. */
public class ConflitoDeEtapaException extends RuntimeException {
    public ConflitoDeEtapaException(String mensagem) {
        super(mensagem);
    }
}
