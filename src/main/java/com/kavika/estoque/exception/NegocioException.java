package com.kavika.estoque.exception;

/** Violação de regra de negócio (resulta em HTTP 422). */
public class NegocioException extends RuntimeException {

    public NegocioException(String mensagem) {
        super(mensagem);
    }
}
