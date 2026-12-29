package com.kavika.estoque.service;

import com.kavika.estoque.domain.ConsumoInsumo;
import com.kavika.estoque.domain.LancamentoProducao;
import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.dto.ConsumoRequest;
import com.kavika.estoque.dto.LancamentoResponse;
import com.kavika.estoque.dto.RegistrarProducaoRequest;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.exception.RecursoNaoEncontradoException;
import com.kavika.estoque.repository.LancamentoRepository;
import com.kavika.estoque.repository.ProdutoRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Regras do lançamento de produção: o operador informa o item criado, quantos foram feitos e quantas peças
 * de cada insumo foram usadas. O serviço baixa os insumos, sobe o item criado e registra tudo no razão.
 */
@Service
public class ProducaoService {

    private static final int TOLERANCIA_FUTURO_MIN = 5;

    private final ProdutoRepository produtos;
    private final LancamentoRepository lancamentos;
    private final EstoqueService estoque;
    private final ApplicationEventPublisher eventos;

    public ProducaoService(ProdutoRepository produtos, LancamentoRepository lancamentos, EstoqueService estoque,
                           ApplicationEventPublisher eventos) {
        this.produtos = produtos;
        this.lancamentos = lancamentos;
        this.estoque = estoque;
        this.eventos = eventos;
    }

    @Transactional
    public LancamentoResponse registrar(RegistrarProducaoRequest req) {
        Produto item = produtos.buscarComReceita(req.itemCriadoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Produto", req.itemCriadoId()));
        if (!item.isItemCriado()) {
            throw new NegocioException("'" + item.getNome() + "' é um insumo; escolha um item criado.");
        }
        if (!item.isAtivo()) {
            throw new NegocioException("O item '" + item.getNome() + "' está inativo.");
        }

        LocalDateTime agora = LocalDateTime.now();
        LocalDateTime quando = req.dataHora() != null ? req.dataHora() : agora;
        if (quando.isAfter(agora.plusMinutes(TOLERANCIA_FUTURO_MIN))) {
            throw new NegocioException("A data/hora do lançamento não pode estar no futuro.");
        }

        Map<Long, Integer> consumo = consolidarConsumo(item, req);
        boolean adicionar = req.adicionarAoEstoque() == null || req.adicionarAoEstoque();

        LancamentoProducao novo = new LancamentoProducao(item, req.quantidade(), limpar(req.operador()),
                limpar(req.observacao()), quando, adicionar);
        Map<Long, Produto> insumos = carregarInsumos(consumo.keySet());
        consumo.forEach((insumoId, qtd) -> novo.adicionarConsumo(insumos.get(insumoId), qtd));
        LancamentoProducao lancamento = lancamentos.save(novo);

        String ref = "Produção #" + lancamento.getId() + " - " + item.getNome() + " x" + req.quantidade();
        for (ConsumoInsumo c : lancamento.getItens()) {
            estoque.aplicar(c.getInsumo(), TipoMovimentacao.CONSUMO_PRODUCAO, c.getQuantidade(), ref, lancamento,
                    quando, false);
        }
        if (adicionar) {
            estoque.aplicar(item, TipoMovimentacao.PRODUCAO, req.quantidade(), ref, lancamento, quando, true);
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return LancamentoResponse.de(lancamento);
    }

    /** Cancela um lançamento: devolve os insumos e retira o item criado do estoque. */
    @Transactional
    public LancamentoResponse estornar(Long id, String motivo) {
        LancamentoProducao lancamento = lancamentos.buscarCompleto(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Lançamento", id));
        LocalDateTime agora = LocalDateTime.now();
        lancamento.estornar(motivo.trim(), agora);

        String ref = "Estorno da produção #" + id + ": " + motivo.trim();
        for (ConsumoInsumo c : lancamento.getItens()) {
            estoque.aplicar(c.getInsumo(), TipoMovimentacao.ESTORNO_CONSUMO, c.getQuantidade(), ref, lancamento,
                    agora, true);
        }
        if (lancamento.isAdicionouAoEstoque()) {
            estoque.aplicar(lancamento.getItemCriado(), TipoMovimentacao.ESTORNO_PRODUCAO,
                    lancamento.getQuantidade(), ref, lancamento, agora, true);
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return LancamentoResponse.de(lancamento);
    }

    @Transactional(readOnly = true)
    public List<LancamentoResponse> listar(LocalDate inicio, LocalDate fim) {
        return lancamentos.buscarPeriodo(inicio.atStartOfDay(), fim.plusDays(1).atStartOfDay()).stream()
                .map(LancamentoResponse::de)
                .toList();
    }

    @Transactional(readOnly = true)
    public LancamentoResponse obter(Long id) {
        return lancamentos.buscarCompleto(id).map(LancamentoResponse::de)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Lançamento", id));
    }

    // ------------------------------------------------------------------ auxiliares

    /** Usa os insumos informados; se nenhum foi informado, calcula pela receita padrão × quantidade. */
    private Map<Long, Integer> consolidarConsumo(Produto item, RegistrarProducaoRequest req) {
        Map<Long, Integer> consumo = new LinkedHashMap<>();
        if (req.itens() != null) {
            for (ConsumoRequest c : req.itens()) {
                consumo.merge(c.insumoId(), c.quantidade(), Integer::sum);
            }
        }
        if (consumo.isEmpty()) {
            item.getReceita().forEach(r -> consumo.merge(r.getInsumo().getId(),
                    Math.multiplyExact(r.getQuantidadePorUnidade(), req.quantidade()), Integer::sum));
        }
        if (consumo.isEmpty()) {
            throw new NegocioException("Informe ao menos um insumo usado (o item '" + item.getNome()
                    + "' não tem receita cadastrada).");
        }
        return consumo;
    }

    private Map<Long, Produto> carregarInsumos(Iterable<Long> ids) {
        Map<Long, Produto> mapa = new LinkedHashMap<>();
        for (Long id : ids) {
            Produto insumo = produtos.findById(id)
                    .orElseThrow(() -> new RecursoNaoEncontradoException("Insumo", id));
            if (!insumo.isInsumo()) {
                throw new NegocioException("'" + insumo.getNome() + "' não é um insumo.");
            }
            if (!insumo.isAtivo()) {
                throw new NegocioException("O insumo '" + insumo.getNome() + "' está inativo.");
            }
            mapa.put(id, insumo);
        }
        return mapa;
    }

    private static String limpar(String texto) {
        return (texto == null || texto.isBlank()) ? null : texto.trim();
    }
}
