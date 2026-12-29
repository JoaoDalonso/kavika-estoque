package com.kavika.estoque.dto;

import com.kavika.estoque.domain.TipoMovimentacao;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Movimentação manual: ENTRADA (compra/recebimento), SAIDA (retirada/venda) ou AJUSTE (inventário).
 * Em AJUSTE, {@code quantidade} é o saldo contado (não a variação).
 */
public record MovimentacaoRequest(
        @NotNull Long produtoId,
        @NotNull TipoMovimentacao tipo,
        @Min(0) @Max(10_000_000) int quantidade,
        @Size(max = 500) String observacao) {
}
