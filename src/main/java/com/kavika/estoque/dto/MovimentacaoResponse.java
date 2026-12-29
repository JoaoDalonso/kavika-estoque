package com.kavika.estoque.dto;

import com.kavika.estoque.domain.Movimentacao;
import com.kavika.estoque.domain.TipoMovimentacao;

import java.time.LocalDateTime;

public record MovimentacaoResponse(
        Long id,
        LocalDateTime dataHora,
        Long produtoId,
        String produtoCodigo,
        String produtoNome,
        TipoMovimentacao tipo,
        String tipoDescricao,
        int delta,
        int saldoApos,
        String observacao,
        Long lancamentoId) {

    public static MovimentacaoResponse de(Movimentacao m) {
        return new MovimentacaoResponse(m.getId(), m.getDataHora(), m.getProduto().getId(),
                m.getProduto().getCodigo(), m.getProduto().getNome(), m.getTipo(), m.getTipo().getDescricao(),
                m.getDelta(), m.getSaldoApos(), m.getObservacao(),
                m.getLancamento() == null ? null : m.getLancamento().getId());
    }
}
