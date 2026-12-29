package com.kavika.estoque.domain;

import com.kavika.estoque.exception.NegocioException;
import jakarta.persistence.CascadeType;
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
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lançamento de produção: "criei {quantidade} do item X e usei estes insumos".
 * É o registro principal feito pelo operador ao final de cada montagem.
 */
@Entity
@Table(name = "lancamento_producao")
public class LancamentoProducao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "data_hora", nullable = false)
    private LocalDateTime dataHora;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_criado_id", nullable = false)
    private Produto itemCriado;

    @Column(nullable = false)
    private int quantidade;

    @Column(length = 80)
    private String operador;

    @Column(length = 500)
    private String observacao;

    /** Se o item criado foi somado ao estoque (ou apenas contabilizado como produção do dia). */
    @Column(name = "adicionou_ao_estoque", nullable = false)
    private boolean adicionouAoEstoque = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatusLancamento status = StatusLancamento.ATIVO;

    @Column(name = "estornado_em")
    private LocalDateTime estornadoEm;

    @Column(name = "motivo_estorno", length = 300)
    private String motivoEstorno;

    @OneToMany(mappedBy = "lancamento", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<ConsumoInsumo> itens = new ArrayList<>();

    protected LancamentoProducao() {
        // JPA
    }

    public LancamentoProducao(Produto itemCriado, int quantidade, String operador, String observacao,
                              LocalDateTime dataHora, boolean adicionouAoEstoque) {
        this.itemCriado = itemCriado;
        this.quantidade = quantidade;
        this.operador = operador;
        this.observacao = observacao;
        this.dataHora = dataHora;
        this.adicionouAoEstoque = adicionouAoEstoque;
    }

    public ConsumoInsumo adicionarConsumo(Produto insumo, int quantidade) {
        ConsumoInsumo consumo = new ConsumoInsumo(this, insumo, quantidade);
        itens.add(consumo);
        return consumo;
    }

    /** Marca o lançamento como estornado. Os movimentos inversos são gerados pelo serviço. */
    public void estornar(String motivo, LocalDateTime quando) {
        if (status == StatusLancamento.ESTORNADO) {
            throw new NegocioException("Este lançamento já foi estornado.");
        }
        this.status = StatusLancamento.ESTORNADO;
        this.motivoEstorno = motivo;
        this.estornadoEm = quando;
    }

    /** Usado apenas na restauração de backups. */
    public void restaurarStatus(StatusLancamento status, LocalDateTime estornadoEm, String motivo) {
        this.status = status;
        this.estornadoEm = estornadoEm;
        this.motivoEstorno = motivo;
    }

    public boolean isAtivo() {
        return status == StatusLancamento.ATIVO;
    }

    public int totalInsumosConsumidos() {
        return itens.stream().mapToInt(ConsumoInsumo::getQuantidade).sum();
    }

    public Long getId() {
        return id;
    }

    public LocalDateTime getDataHora() {
        return dataHora;
    }

    public Produto getItemCriado() {
        return itemCriado;
    }

    public int getQuantidade() {
        return quantidade;
    }

    public String getOperador() {
        return operador;
    }

    public String getObservacao() {
        return observacao;
    }

    public boolean isAdicionouAoEstoque() {
        return adicionouAoEstoque;
    }

    public StatusLancamento getStatus() {
        return status;
    }

    public LocalDateTime getEstornadoEm() {
        return estornadoEm;
    }

    public String getMotivoEstorno() {
        return motivoEstorno;
    }

    public List<ConsumoInsumo> getItens() {
        return Collections.unmodifiableList(itens);
    }
}
