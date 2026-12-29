package com.kavika.estoque.dto;

import com.kavika.estoque.domain.ComponenteReceita;

/** Linha da receita padrão devolvida pela API. */
public record ReceitaItemResponse(Long insumoId, String insumoCodigo, String insumoNome, String unidade,
                                  int quantidadePorUnidade) {

    public static ReceitaItemResponse de(ComponenteReceita c) {
        return new ReceitaItemResponse(c.getInsumo().getId(), c.getInsumo().getCodigo(), c.getInsumo().getNome(),
                c.getInsumo().getUnidade(), c.getQuantidadePorUnidade());
    }
}
