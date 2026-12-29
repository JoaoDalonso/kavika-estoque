package com.kavika.estoque.service;

import com.kavika.estoque.config.KavikaProperties;
import com.kavika.estoque.domain.LancamentoProducao;
import com.kavika.estoque.domain.Movimentacao;
import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.dto.MovimentacaoRequest;
import com.kavika.estoque.dto.MovimentacaoResponse;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.exception.RecursoNaoEncontradoException;
import com.kavika.estoque.repository.MovimentacaoRepository;
import com.kavika.estoque.repository.ProdutoRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Único ponto que altera saldos: aplica a variação no {@link Produto} e grava a {@link Movimentacao} correspondente.
 */
@Service
public class EstoqueService {

    private final ProdutoRepository produtos;
    private final MovimentacaoRepository movimentacoes;
    private final KavikaProperties props;
    private final ApplicationEventPublisher eventos;

    public EstoqueService(ProdutoRepository produtos, MovimentacaoRepository movimentacoes, KavikaProperties props,
                          ApplicationEventPublisher eventos) {
        this.produtos = produtos;
        this.movimentacoes = movimentacoes;
        this.props = props;
        this.eventos = eventos;
    }

    /**
     * Aplica uma movimentação de sentido fixo (entrada/saída/produção/consumo/estorno).
     *
     * @param forcar ignora a regra de saldo negativo (usado em estornos, que sempre devem ser possíveis)
     */
    Movimentacao aplicar(Produto produto, TipoMovimentacao tipo, int quantidade, String observacao,
                         LancamentoProducao lancamento, LocalDateTime quando, boolean forcar) {
        int sentido = tipo.getSentido();
        if (sentido == 0) {
            throw new IllegalArgumentException("Use ajustar() para movimentações de ajuste.");
        }
        if (sentido > 0) {
            produto.creditar(quantidade);
        } else {
            produto.debitar(quantidade, forcar || props.permitirSaldoNegativo());
        }
        return movimentacoes.save(new Movimentacao(produto, tipo, sentido * quantidade, produto.getSaldoAtual(),
                quando, observacao, lancamento));
    }

    /** Registra uma movimentação manual (entrada, saída ou ajuste de inventário). */
    @Transactional
    public MovimentacaoResponse registrarManual(MovimentacaoRequest req) {
        if (!req.tipo().isManual()) {
            throw new NegocioException("Tipo de movimentação não permitido manualmente: " + req.tipo());
        }
        Produto produto = produtos.findById(req.produtoId())
                .orElseThrow(() -> new RecursoNaoEncontradoException("Produto", req.produtoId()));
        if (!produto.isAtivo()) {
            throw new NegocioException("O produto '" + produto.getNome() + "' está inativo.");
        }
        LocalDateTime agora = LocalDateTime.now();
        Movimentacao mov;
        if (req.tipo() == TipoMovimentacao.AJUSTE) {
            int delta = produto.ajustarPara(req.quantidade());
            String obs = (req.observacao() == null || req.observacao().isBlank())
                    ? "Contagem de inventário" : req.observacao();
            mov = movimentacoes.save(new Movimentacao(produto, TipoMovimentacao.AJUSTE, delta,
                    produto.getSaldoAtual(), agora, obs, null));
        } else {
            if (req.quantidade() <= 0) {
                throw new NegocioException("A quantidade deve ser maior que zero.");
            }
            mov = aplicar(produto, req.tipo(), req.quantidade(), req.observacao(), null, agora, false);
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return MovimentacaoResponse.de(mov);
    }

    @Transactional(readOnly = true)
    public List<MovimentacaoResponse> listar(LocalDate inicio, LocalDate fim, Long produtoId) {
        LocalDateTime de = inicio.atStartOfDay();
        LocalDateTime ate = fim.plusDays(1).atStartOfDay();
        List<Movimentacao> lista = produtoId == null
                ? movimentacoes.buscarPeriodo(de, ate)
                : movimentacoes.buscarPeriodoDoProduto(produtoId, de, ate);
        return lista.stream().map(MovimentacaoResponse::de).toList();
    }
}
