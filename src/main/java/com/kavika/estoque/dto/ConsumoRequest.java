package com.kavika.estoque.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Quantidade de um insumo usada em um lançamento de produção. */
public record ConsumoRequest(@NotNull Long insumoId, @Min(1) int quantidade) {
}
