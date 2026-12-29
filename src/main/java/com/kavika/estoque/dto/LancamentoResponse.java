package com.kavika.estoque.dto;

import com.kavika.estoque.domain.ConsumoInsumo;
import com.kavika.estoque.domain.LancamentoProducao;
import com.kavika.estoque.domain.StatusLancamento;

import java.time.LocalDateTime;
import java.util.List;

public record LancamentoResponse(
        Long id,
        LocalDateTime dataHora,
        Long itemCriadoId,
        String itemCriadoCodigo,
        String itemCriadoNome,
        int quantidade,
        String operador,
        String observacao,
        boolean adicionouAoEstoque,
        StatusLancamento status,
        LocalDateTime estornadoEm,
        String motivoEstorno,
        int totalInsumos,
        List<Consumo> itens) {

    public record Consumo(Long insumoId, String insumoCodigo, String insumoNome, String unidade, int quantidade) {

        static Consumo de(ConsumoInsumo c) {
            return new Consumo(c.getInsumo().getId(), c.getInsumo().getCodigo(), c.getInsumo().getNome(),
                    c.getInsumo().getUnidade(), c.getQuantidade());
        }
    }

    public static LancamentoResponse de(LancamentoProducao l) {
        return new LancamentoResponse(l.getId(), l.getDataHora(), l.getItemCriado().getId(),
                l.getItemCriado().getCodigo(), l.getItemCriado().getNome(), l.getQuantidade(), l.getOperador(),
                l.getObservacao(), l.isAdicionouAoEstoque(), l.getStatus(), l.getEstornadoEm(), l.getMotivoEstorno(),
                l.totalInsumosConsumidos(), l.getItens().stream().map(Consumo::de).toList());
    }
}
