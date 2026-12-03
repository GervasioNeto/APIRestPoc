package com.example.painel.exceptions;

import org.springframework.http.HttpStatus;

/** Paciente, consultório etc. inexistente: 404. */
public class RecursoNaoEncontradoException extends NegocioException {
    public RecursoNaoEncontradoException(String mensagem) {
        super(HttpStatus.NOT_FOUND, mensagem);
    }
}
