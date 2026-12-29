package com.kavika.estoque.domain;

/** Classificação de um produto no estoque. */
public enum TipoProduto {

    /** Peça/matéria-prima que é consumida (ex.: mão francesa, parafuso). */
    INSUMO("Insumo"),
    /** Produto montado/fabricado a partir de insumos. */
    ITEM_CRIADO("Item criado");

    private final String descricao;

    TipoProduto(String descricao) {
        this.descricao = descricao;
    }

    public String getDescricao() {
        return descricao;
    }
}
