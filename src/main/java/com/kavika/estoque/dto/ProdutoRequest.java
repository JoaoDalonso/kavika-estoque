package com.kavika.estoque.dto;

import com.kavika.estoque.domain.TipoProduto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Cadastro/edição de produto.
 *
 * @param saldoInicial usado somente na criação (gera uma movimentação de entrada)
 * @param receita      somente para ITEM_CRIADO; opcional
 */
public record ProdutoRequest(
        @NotBlank @Size(max = 40) String codigo,
        @NotBlank @Size(max = 150) String nome,
        @NotNull TipoProduto tipo,
        @Size(max = 20) String unidade,
        @PositiveOrZero Integer estoqueMinimo,
        @PositiveOrZero Integer saldoInicial,
        List<@Valid ReceitaItemRequest> receita) {
}
