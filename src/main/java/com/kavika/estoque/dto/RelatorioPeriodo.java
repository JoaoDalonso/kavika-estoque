package com.kavika.estoque.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Fechamento/relatório de um período, base da tela de relatórios e da planilha Excel. */
public record RelatorioPeriodo(
        LocalDate inicio,
        LocalDate fim,
        LocalDateTime geradoEm,
        Totais totais,
        List<ProducaoPorItem> producaoPorItem,
        List<ConsumoPorInsumo> consumoPorInsumo,
        List<CalculoItemInsumo> calculoPorItem,
        List<FechamentoDia> porDia,
        List<LancamentoResponse> lancamentos,
        List<MovimentacaoResponse> movimentacoes,
        List<ProdutoResponse> estoque) {

    /**
     * @param lancamentosAtivos   lançamentos válidos (não estornados)
     * @param itensProduzidos     soma das quantidades criadas
     * @param insumosConsumidos   soma de todas as peças gastas
     * @param estornados          lançamentos cancelados no período
     * @param entradas            peças recebidas (movimentações ENTRADA)
     * @param saidasAvulsas       peças retiradas fora de produção (movimentações SAIDA)
     * @param produtosEmAlerta    produtos com saldo negativo ou abaixo do mínimo (situação atual)
     */
    public record Totais(int lancamentosAtivos, long itensProduzidos, long insumosConsumidos, int estornados,
                         long entradas, long saidasAvulsas, int produtosEmAlerta) {
    }

    public record ProducaoPorItem(Long itemId, String codigo, String nome, long quantidade, int lancamentos) {
    }

    public record ConsumoPorInsumo(Long insumoId, String codigo, String nome, String unidade, long quantidade,
                                   int saldoAtual) {
    }

    /** Cálculo: para o item X, foram produzidas N unidades e consumidos M do insumo Y. */
    public record CalculoItemInsumo(Long itemId, String itemCodigo, String itemNome, long itemProduzido,
                                    Long insumoId, String insumoCodigo, String insumoNome, long insumoConsumido) {
    }

    public record FechamentoDia(LocalDate data, int lancamentos, long itensProduzidos, long insumosConsumidos) {
    }
}
