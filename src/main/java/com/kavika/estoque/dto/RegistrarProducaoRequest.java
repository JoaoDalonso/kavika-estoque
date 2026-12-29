package com.kavika.estoque.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Lançamento de produção.
 *
 * @param itens              insumos realmente usados; se vazio, usa a receita padrão × quantidade
 * @param adicionarAoEstoque se {@code false}, apenas soma a produção do dia sem subir o saldo do item criado
 * @param dataHora           opcional; padrão = agora (permite lançar um esquecimento de ontem)
 */
public record RegistrarProducaoRequest(
        @NotNull Long itemCriadoId,
        @Min(1) @Max(1_000_000) int quantidade,
        @Size(max = 80) String operador,
        @Size(max = 500) String observacao,
        LocalDateTime dataHora,
        Boolean adicionarAoEstoque,
        List<@Valid ConsumoRequest> itens) {
}
