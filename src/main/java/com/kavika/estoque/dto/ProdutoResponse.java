package com.kavika.estoque.dto;

import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.domain.TipoProduto;

import java.util.List;

public record ProdutoResponse(
        Long id,
        String codigo,
        String nome,
        TipoProduto tipo,
        String tipoDescricao,
        String unidade,
        int saldoAtual,
        int estoqueMinimo,
        boolean ativo,
        String situacao,
        List<ReceitaItemResponse> receita) {

    public static ProdutoResponse de(Produto p) {
        String situacao = p.isSaldoNegativo() ? "NEGATIVO" : p.isAbaixoDoMinimo() ? "BAIXO" : "OK";
        List<ReceitaItemResponse> receita = p.isItemCriado()
                ? p.getReceita().stream().map(ReceitaItemResponse::de).toList()
                : List.of();
        return new ProdutoResponse(p.getId(), p.getCodigo(), p.getNome(), p.getTipo(), p.getTipo().getDescricao(),
                p.getUnidade(), p.getSaldoAtual(), p.getEstoqueMinimo(), p.isAtivo(), situacao, receita);
    }
}
