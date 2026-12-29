package com.kavika.estoque.dto;

import com.kavika.estoque.domain.StatusLancamento;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.domain.TipoProduto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Cópia integral do banco em JSON, gravada automaticamente no HD.
 * Referencia produtos pelo código (estável) e lançamentos pelo id original.
 */
public record SnapshotBackup(
        int versao,
        LocalDateTime geradoEm,
        List<ProdutoBackup> produtos,
        List<LancamentoBackup> lancamentos,
        List<MovimentacaoBackup> movimentacoes) {

    public static final int VERSAO_ATUAL = 1;

    public record ProdutoBackup(String codigo, String nome, TipoProduto tipo, String unidade, int saldoAtual,
                                int estoqueMinimo, boolean ativo, LocalDateTime criadoEm,
                                List<ReceitaBackup> receita) {
    }

    public record ReceitaBackup(String insumoCodigo, int quantidadePorUnidade) {
    }

    public record LancamentoBackup(Long id, LocalDateTime dataHora, String itemCodigo, int quantidade,
                                   String operador, String observacao, boolean adicionouAoEstoque,
                                   StatusLancamento status, LocalDateTime estornadoEm, String motivoEstorno,
                                   List<ConsumoBackup> itens) {
    }

    public record ConsumoBackup(String insumoCodigo, int quantidade) {
    }

    public record MovimentacaoBackup(LocalDateTime dataHora, String produtoCodigo, TipoMovimentacao tipo, int delta,
                                     int saldoApos, String observacao, Long lancamentoId) {
    }
}
