package com.kavika.estoque.exception;

/** Saldo insuficiente para a saída solicitada (somente quando saldo negativo não é permitido). */
public class EstoqueInsuficienteException extends NegocioException {

    public EstoqueInsuficienteException(String nomeProduto, int saldo, int solicitado) {
        super("Estoque insuficiente de '%s': saldo %d, necessário %d.".formatted(nomeProduto, saldo, solicitado));
    }
}
