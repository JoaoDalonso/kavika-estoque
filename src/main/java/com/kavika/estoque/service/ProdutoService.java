package com.kavika.estoque.service;

import com.kavika.estoque.domain.Produto;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.domain.TipoProduto;
import com.kavika.estoque.dto.ProdutoRequest;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.ReceitaItemRequest;
import com.kavika.estoque.exception.NegocioException;
import com.kavika.estoque.exception.RecursoNaoEncontradoException;
import com.kavika.estoque.repository.ProdutoRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Cadastro de produtos (insumos e itens criados) e suas receitas padrão. */
@Service
public class ProdutoService {

    private final ProdutoRepository produtos;
    private final EstoqueService estoque;
    private final ApplicationEventPublisher eventos;

    public ProdutoService(ProdutoRepository produtos, EstoqueService estoque, ApplicationEventPublisher eventos) {
        this.produtos = produtos;
        this.estoque = estoque;
        this.eventos = eventos;
    }

    @Transactional(readOnly = true)
    public List<ProdutoResponse> listar(TipoProduto tipo, String busca, boolean incluirInativos) {
        String termo = busca == null ? "" : busca.trim().toLowerCase(Locale.ROOT);
        return produtos.listarTodosComReceita().stream()
                .filter(p -> incluirInativos || p.isAtivo())
                .filter(p -> tipo == null || p.getTipo() == tipo)
                .filter(p -> termo.isEmpty()
                        || p.getNome().toLowerCase(Locale.ROOT).contains(termo)
                        || p.getCodigo().toLowerCase(Locale.ROOT).contains(termo))
                .map(ProdutoResponse::de)
                .toList();
    }

    @Transactional(readOnly = true)
    public ProdutoResponse obter(Long id) {
        return ProdutoResponse.de(buscar(id));
    }

    @Transactional
    public ProdutoResponse criar(ProdutoRequest req) {
        String codigo = req.codigo().trim();
        if (produtos.existsByCodigoIgnoreCase(codigo)) {
            throw new NegocioException("Já existe um produto com o código '" + codigo + "'.");
        }
        Produto produto = new Produto(codigo, req.nome().trim(), req.tipo(), req.unidade(),
                valor(req.estoqueMinimo()));
        aplicarReceita(produto, req.receita());
        produto = produtos.save(produto);

        int saldoInicial = valor(req.saldoInicial());
        if (saldoInicial > 0) {
            estoque.aplicar(produto, TipoMovimentacao.ENTRADA, saldoInicial, "Saldo inicial", null,
                    LocalDateTime.now(), true);
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return ProdutoResponse.de(produto);
    }

    @Transactional
    public ProdutoResponse atualizar(Long id, ProdutoRequest req) {
        Produto produto = buscar(id);
        if (produto.getTipo() != req.tipo()) {
            throw new NegocioException("O tipo do produto não pode ser alterado depois de criado.");
        }
        String codigo = req.codigo().trim();
        produtos.findByCodigoIgnoreCase(codigo).ifPresent(outro -> {
            if (!outro.getId().equals(id)) {
                throw new NegocioException("Já existe um produto com o código '" + codigo + "'.");
            }
        });
        produto.atualizarCadastro(codigo, req.nome().trim(), req.unidade(), valor(req.estoqueMinimo()));
        if (produto.isItemCriado() && req.receita() != null) {
            produto.limparReceita();
            produtos.saveAndFlush(produto); // remove as linhas antigas antes de inserir as novas
            aplicarReceita(produto, req.receita());
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return ProdutoResponse.de(produtos.save(produto));
    }

    /** Inativa (não exclui, para preservar o histórico). */
    @Transactional
    public ProdutoResponse alterarAtivo(Long id, boolean ativo) {
        Produto produto = buscar(id);
        if (ativo) {
            produto.reativar();
        } else {
            produto.inativar();
        }
        eventos.publishEvent(EstoqueAlteradoEvent.agora());
        return ProdutoResponse.de(produto);
    }

    private void aplicarReceita(Produto produto, List<ReceitaItemRequest> receita) {
        if (receita == null || receita.isEmpty()) {
            return;
        }
        if (!produto.isItemCriado()) {
            throw new NegocioException("Apenas itens criados podem ter receita.");
        }
        Map<Long, Integer> consolidada = new LinkedHashMap<>();
        for (ReceitaItemRequest linha : receita) {
            consolidada.merge(linha.insumoId(), linha.quantidadePorUnidade(), Integer::sum);
        }
        consolidada.forEach((insumoId, qtd) -> {
            Produto insumo = buscar(insumoId);
            if (!insumo.isInsumo()) {
                throw new NegocioException("'" + insumo.getNome() + "' não é um insumo e não pode compor a receita.");
            }
            produto.adicionarComponente(insumo, qtd);
        });
    }

    private Produto buscar(Long id) {
        return produtos.buscarComReceita(id).orElseThrow(() -> new RecursoNaoEncontradoException("Produto", id));
    }

    private static int valor(Integer v) {
        return v == null ? 0 : v;
    }
}
