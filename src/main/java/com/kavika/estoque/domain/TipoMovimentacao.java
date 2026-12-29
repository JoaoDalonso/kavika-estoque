package com.kavika.estoque.domain;

/** Tipos de movimentação do estoque. O sentido define se soma (+1), subtrai (-1) ou é calculado (0). */
public enum TipoMovimentacao {

    ENTRADA(1, "Entrada"),
    SAIDA(-1, "Saída"),
    PRODUCAO(1, "Produção (item criado)"),
    CONSUMO_PRODUCAO(-1, "Consumo em produção"),
    ESTORNO_PRODUCAO(-1, "Estorno de produção"),
    ESTORNO_CONSUMO(1, "Estorno de consumo"),
    AJUSTE(0, "Ajuste de inventário");

    private final int sentido;
    private final String descricao;

    TipoMovimentacao(int sentido, String descricao) {
        this.sentido = sentido;
        this.descricao = descricao;
    }

    public int getSentido() {
        return sentido;
    }

    public String getDescricao() {
        return descricao;
    }

    /** Tipos que o usuário pode lançar manualmente. */
    public boolean isManual() {
        return this == ENTRADA || this == SAIDA || this == AJUSTE;
    }
}
