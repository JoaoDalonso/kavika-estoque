package com.kavika.estoque.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Quantidade de um insumo gasta em um lançamento de produção. */
@Entity
@Table(name = "consumo_insumo")
public class ConsumoInsumo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lancamento_id", nullable = false)
    private LancamentoProducao lancamento;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "insumo_id", nullable = false)
    private Produto insumo;

    @Column(nullable = false)
    private int quantidade;

    protected ConsumoInsumo() {
        // JPA
    }

    ConsumoInsumo(LancamentoProducao lancamento, Produto insumo, int quantidade) {
        this.lancamento = lancamento;
        this.insumo = insumo;
        this.quantidade = quantidade;
    }

    public Long getId() {
        return id;
    }

    public LancamentoProducao getLancamento() {
        return lancamento;
    }

    public Produto getInsumo() {
        return insumo;
    }

    public int getQuantidade() {
        return quantidade;
    }
}
