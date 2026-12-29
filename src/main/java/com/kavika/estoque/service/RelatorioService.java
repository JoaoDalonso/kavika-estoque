package com.kavika.estoque.service;

import com.kavika.estoque.domain.ConsumoInsumo;
import com.kavika.estoque.domain.LancamentoProducao;
import com.kavika.estoque.domain.Movimentacao;
import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.dto.LancamentoResponse;
import com.kavika.estoque.dto.MovimentacaoResponse;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.RelatorioPeriodo;
import com.kavika.estoque.dto.RelatorioPeriodo.CalculoItemInsumo;
import com.kavika.estoque.dto.RelatorioPeriodo.ConsumoPorInsumo;
import com.kavika.estoque.dto.RelatorioPeriodo.FechamentoDia;
import com.kavika.estoque.dto.RelatorioPeriodo.ProducaoPorItem;
import com.kavika.estoque.dto.RelatorioPeriodo.Totais;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.repository.LancamentoRepository;
import com.kavika.estoque.repository.MovimentacaoRepository;
import com.kavika.estoque.repository.ProdutoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Consolida lançamentos e movimentações de um período (fechamento do dia, semana, mês...). */
@Service
public class RelatorioService {

    public static final LocalDate INICIO_HISTORICO = LocalDate.of(2000, 1, 1);
    private static final long LIMITE_DIAS = 400;

    private final LancamentoRepository lancamentos;
    private final MovimentacaoRepository movimentacoes;
    private final ProdutoRepository produtos;

    public RelatorioService(LancamentoRepository lancamentos, MovimentacaoRepository movimentacoes,
                            ProdutoRepository produtos) {
        this.lancamentos = lancamentos;
        this.movimentacoes = movimentacoes;
        this.produtos = produtos;
    }

    /** Relatório de um período limitado (telas e downloads do usuário). */
    @Transactional(readOnly = true)
    public RelatorioPeriodo gerar(LocalDate inicio, LocalDate fim) {
        if (inicio.isAfter(fim)) {
            throw new NegocioException("A data inicial não pode ser posterior à data final.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) > LIMITE_DIAS) {
            throw new NegocioException("O período máximo do relatório é de " + LIMITE_DIAS + " dias.");
        }
        return consolidar(inicio, fim);
    }

    /** Relatório com todo o histórico (uso interno do backup). */
    @Transactional(readOnly = true)
    public RelatorioPeriodo gerarCompleto() {
        return consolidar(INICIO_HISTORICO, LocalDate.now());
    }

    private RelatorioPeriodo consolidar(LocalDate inicio, LocalDate fim) {
        LocalDateTime de = inicio.atStartOfDay();
        LocalDateTime ate = fim.plusDays(1).atStartOfDay();

        List<LancamentoProducao> todos = lancamentos.buscarPeriodo(de, ate);
        List<LancamentoProducao> ativos = todos.stream().filter(LancamentoProducao::isAtivo).toList();
        List<Movimentacao> movs = movimentacoes.buscarPeriodo(de, ate);
        List<Produto> estoque = produtos.listarTodosComReceita();

        // --- produção por item criado
        Map<Long, long[]> producao = new LinkedHashMap<>(); // [quantidade, lançamentos]
        Map<Long, Produto> itens = new LinkedHashMap<>();
        // --- consumo por insumo
        Map<Long, Long> consumo = new LinkedHashMap<>();
        Map<Long, Produto> insumos = new LinkedHashMap<>();
        // --- cálculo item x insumo
        Map<Long, Map<Long, Long>> calculo = new LinkedHashMap<>();
        // --- por dia
        Map<LocalDate, long[]> dias = new TreeMap<>(); // [lançamentos, produzidos, consumidos]

        for (LancamentoProducao l : ativos) {
            Produto item = l.getItemCriado();
            itens.putIfAbsent(item.getId(), item);
            long[] p = producao.computeIfAbsent(item.getId(), k -> new long[2]);
            p[0] += l.getQuantidade();
            p[1]++;

            long[] dia = dias.computeIfAbsent(l.getDataHora().toLocalDate(), k -> new long[3]);
            dia[0]++;
            dia[1] += l.getQuantidade();

            for (ConsumoInsumo c : l.getItens()) {
                Produto insumo = c.getInsumo();
                insumos.putIfAbsent(insumo.getId(), insumo);
                consumo.merge(insumo.getId(), (long) c.getQuantidade(), Long::sum);
                calculo.computeIfAbsent(item.getId(), k -> new LinkedHashMap<>())
                        .merge(insumo.getId(), (long) c.getQuantidade(), Long::sum);
                dia[2] += c.getQuantidade();
            }
        }

        List<ProducaoPorItem> producaoPorItem = producao.entrySet().stream()
                .map(e -> {
                    Produto p = itens.get(e.getKey());
                    return new ProducaoPorItem(p.getId(), p.getCodigo(), p.getNome(), e.getValue()[0],
                            (int) e.getValue()[1]);
                })
                .sorted(Comparator.comparingLong(ProducaoPorItem::quantidade).reversed())
                .toList();

        List<ConsumoPorInsumo> consumoPorInsumo = consumo.entrySet().stream()
                .map(e -> {
                    Produto p = insumos.get(e.getKey());
                    return new ConsumoPorInsumo(p.getId(), p.getCodigo(), p.getNome(), p.getUnidade(), e.getValue(),
                            p.getSaldoAtual());
                })
                .sorted(Comparator.comparingLong(ConsumoPorInsumo::quantidade).reversed())
                .toList();

        List<CalculoItemInsumo> calculoPorItem = new ArrayList<>();
        calculo.forEach((itemId, porInsumo) -> {
            Produto item = itens.get(itemId);
            long produzido = producao.get(itemId)[0];
            porInsumo.forEach((insumoId, qtd) -> {
                Produto insumo = insumos.get(insumoId);
                calculoPorItem.add(new CalculoItemInsumo(itemId, item.getCodigo(), item.getNome(), produzido,
                        insumoId, insumo.getCodigo(), insumo.getNome(), qtd));
            });
        });
        calculoPorItem.sort(Comparator.comparing(CalculoItemInsumo::itemNome)
                .thenComparing(CalculoItemInsumo::insumoNome));

        List<FechamentoDia> porDia = dias.entrySet().stream()
                .map(e -> new FechamentoDia(e.getKey(), (int) e.getValue()[0], e.getValue()[1], e.getValue()[2]))
                .toList();

        long entradas = movs.stream().filter(m -> m.getTipo() == TipoMovimentacao.ENTRADA)
                .mapToLong(Movimentacao::getDelta).sum();
        long saidas = movs.stream().filter(m -> m.getTipo() == TipoMovimentacao.SAIDA)
                .mapToLong(m -> -m.getDelta()).sum();
        int emAlerta = (int) estoque.stream()
                .filter(p -> p.isAtivo() && (p.isSaldoNegativo() || p.isAbaixoDoMinimo())).count();

        Totais totais = new Totais(ativos.size(),
                ativos.stream().mapToLong(LancamentoProducao::getQuantidade).sum(),
                consumo.values().stream().mapToLong(Long::longValue).sum(),
                todos.size() - ativos.size(), entradas, saidas, emAlerta);

        return new RelatorioPeriodo(inicio, fim, LocalDateTime.now(), totais, producaoPorItem, consumoPorInsumo,
                calculoPorItem, porDia,
                todos.stream().map(LancamentoResponse::de).toList(),
                movs.stream().map(MovimentacaoResponse::de).toList(),
                estoque.stream().map(ProdutoResponse::de).toList());
    }
}
