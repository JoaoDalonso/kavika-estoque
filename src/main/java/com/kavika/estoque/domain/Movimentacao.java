package com.kavika.estoque.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Razão (ledger) do estoque: cada alteração de saldo gera uma movimentação imutável,
 * com a variação ({@code delta}) e o saldo resultante.
 */
@Entity
@Table(name = "movimentacao")
public class Movimentacao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_hora", nullable = false)
    private LocalDateTime dataHora;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "produto_id", nullable = false)
    private Produto produto;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TipoMovimentacao tipo;

    /** Variação com sinal (+ entrada, - saída). */
    @Column(nullable = false)
    private int delta;

    @Column(name = "saldo_apos", nullable = false)
    private int saldoApos;

    @Column(length = 500)
    private String observacao;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lancamento_id")
    private LancamentoProducao lancamento;

    protected Movimentacao() {
        // JPA
    }

    public Movimentacao(Produto produto, TipoMovimentacao tipo, int delta, int saldoApos, LocalDateTime dataHora,
                        String observacao, LancamentoProducao lancamento) {
        this.produto = produto;
        this.tipo = tipo;
        this.delta = delta;
        this.saldoApos = saldoApos;
        this.dataHora = dataHora;
        this.observacao = observacao;
        this.lancamento = lancamento;
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getDataHora() {
        return dataHora;
    }

    public Produto getProduto() {
        return produto;
    }

    public TipoMovimentacao getTipo() {
        return tipo;
    }

    public int getDelta() {
        return delta;
    }

    public int getSaldoApos() {
        return saldoApos;
    }

    public String getObservacao() {
        return observacao;
    }

    public LancamentoProducao getLancamento() {
        return lancamento;
    }
}
