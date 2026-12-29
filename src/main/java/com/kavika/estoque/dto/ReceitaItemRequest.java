package com.kavika.estoque.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Linha da receita padrão enviada no cadastro do item criado. */
public record ReceitaItemRequest(@NotNull Long insumoId, @Min(1) int quantidadePorUnidade) {
}
