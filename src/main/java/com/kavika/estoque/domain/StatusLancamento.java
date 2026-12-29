package com.kavika.estoque.domain;

public enum StatusLancamento {
    ATIVO("Ativo"),
    ESTORNADO("Estornado");

    private final String descricao;

    StatusLancamento(String descricao) {
        this.descricao = descricao;
    }

    public String getDescricao() {
        return descricao;
    }
}
