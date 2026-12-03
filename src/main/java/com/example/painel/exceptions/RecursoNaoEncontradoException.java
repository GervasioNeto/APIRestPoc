package com.example.painel.exceptions;

/** Paciente, consultório etc. inexistente: o handler global responde 404. */
public class RecursoNaoEncontradoException extends RuntimeException {
    public RecursoNaoEncontradoException(String mensagem) {
        super(mensagem);
    }
}
