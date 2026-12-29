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

/** Linha da receita padrão: quantidade de um insumo necessária para produzir 1 unidade do item criado. */
@Entity
@Table(name = "componente_receita")
public class ComponenteReceita {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_criado_id", nullable = false)
    private Produto itemCriado;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "insumo_id", nullable = false)
    private Produto insumo;

    @Column(name = "quantidade_por_unidade", nullable = false)
    private int quantidadePorUnidade;

    protected ComponenteReceita() {
        // JPA
    }

    ComponenteReceita(Produto itemCriado, Produto insumo, int quantidadePorUnidade) {
        this.itemCriado = itemCriado;
        this.insumo = insumo;
        this.quantidadePorUnidade = quantidadePorUnidade;
    }

    public Long getId() {
        return id;
    }

    public Produto getItemCriado() {
        return itemCriado;
    }

    public Produto getInsumo() {
        return insumo;
    }

    public int getQuantidadePorUnidade() {
        return quantidadePorUnidade;
    }
}
