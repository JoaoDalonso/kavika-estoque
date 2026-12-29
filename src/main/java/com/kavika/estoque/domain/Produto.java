package com.kavika.estoque.domain;

import com.kavika.estoque.exception.EstoqueInsuficienteException;
import com.kavika.estoque.exception.NegocioException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Produto do estoque: um insumo (peça consumida) ou um item criado (montado a partir de insumos).
 * Concentra as regras de saldo (creditar/debitar/ajustar).
 */
@Entity
@Table(name = "produto")
public class Produto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String codigo;

    @Column(nullable = false, length = 150)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoProduto tipo;

    @Column(nullable = false, length = 20)
    private String unidade = "un";

    @Column(name = "saldo_atual", nullable = false)
    private int saldoAtual;

    @Column(name = "estoque_minimo", nullable = false)
    private int estoqueMinimo;

    @Column(nullable = false)
    private boolean ativo = true;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm = LocalDateTime.now();

    @Version
    @Column(nullable = false)
    private long versao;

    /** Receita padrão (apenas para ITEM_CRIADO): insumos necessários para produzir 1 unidade. */
    @OneToMany(mappedBy = "itemCriado", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ComponenteReceita> receita = new ArrayList<>();

    protected Produto() {
        // JPA
    }

    public Produto(String codigo, String nome, TipoProduto tipo, String unidade, int estoqueMinimo) {
        this.codigo = codigo;
        this.nome = nome;
        this.tipo = tipo;
        this.unidade = (unidade == null || unidade.isBlank()) ? "un" : unidade.trim();
        this.estoqueMinimo = estoqueMinimo;
    }

    // ---------------------------------------------------------------- regras de saldo

    /** Soma {@code quantidade} ao saldo. */
    public void creditar(int quantidade) {
        exigirPositiva(quantidade);
        saldoAtual += quantidade;
    }

    /**
     * Subtrai {@code quantidade} do saldo.
     *
     * @param permitirNegativo se {@code false}, falha quando o saldo não é suficiente
     */
    public void debitar(int quantidade, boolean permitirNegativo) {
        exigirPositiva(quantidade);
        if (!permitirNegativo && saldoAtual < quantidade) {
            throw new EstoqueInsuficienteException(nome, saldoAtual, quantidade);
        }
        saldoAtual -= quantidade;
    }

    /** Define o saldo contado (inventário) e devolve a variação aplicada. */
    public int ajustarPara(int novoSaldo) {
        int delta = novoSaldo - saldoAtual;
        saldoAtual = novoSaldo;
        return delta;
    }

    private static void exigirPositiva(int quantidade) {
        if (quantidade <= 0) {
            throw new NegocioException("A quantidade deve ser maior que zero.");
        }
    }

    public boolean isSaldoNegativo() {
        return saldoAtual < 0;
    }

    public boolean isAbaixoDoMinimo() {
        return estoqueMinimo > 0 && saldoAtual >= 0 && saldoAtual <= estoqueMinimo;
    }

    public boolean isInsumo() {
        return tipo == TipoProduto.INSUMO;
    }

    public boolean isItemCriado() {
        return tipo == TipoProduto.ITEM_CRIADO;
    }

    // ---------------------------------------------------------------- receita

    public void adicionarComponente(Produto insumo, int quantidadePorUnidade) {
        if (!isItemCriado()) {
            throw new NegocioException("Somente itens criados possuem receita.");
        }
        receita.add(new ComponenteReceita(this, insumo, quantidadePorUnidade));
    }

    public void limparReceita() {
        receita.clear();
    }

    public List<ComponenteReceita> getReceita() {
        return Collections.unmodifiableList(receita);
    }

    // ---------------------------------------------------------------- edição de cadastro

    public void atualizarCadastro(String codigo, String nome, String unidade, int estoqueMinimo) {
        this.codigo = codigo;
        this.nome = nome;
        this.unidade = (unidade == null || unidade.isBlank()) ? "un" : unidade.trim();
        this.estoqueMinimo = estoqueMinimo;
    }

    public void inativar() {
        this.ativo = false;
    }

    public void reativar() {
        this.ativo = true;
    }

    // ---------------------------------------------------------------- getters

    public Long getId() {
        return id;
    }

    public String getCodigo() {
        return codigo;
    }

    public String getNome() {
        return nome;
    }

    public TipoProduto getTipo() {
        return tipo;
    }

    public String getUnidade() {
        return unidade;
    }

    public int getSaldoAtual() {
        return saldoAtual;
    }

    public int getEstoqueMinimo() {
        return estoqueMinimo;
    }

    public boolean isAtivo() {
        return ativo;
    }

    public LocalDateTime getCriadoEm() {
        return criadoEm;
    }

    @Override
    public String toString() {
        return "Produto[" + codigo + " - " + nome + "]";
    }
}
