package com.kavika.estoque.service;

import com.kavika.estoque.domain.StatusLancamento;
import com.kavika.estoque.domain.TipoMovimentacao;
import com.kavika.estoque.domain.TipoProduto;
import com.kavika.estoque.dto.ConsumoRequest;
import com.kavika.estoque.dto.LancamentoResponse;
import com.kavika.estoque.dto.MovimentacaoRequest;
import com.kavika.estoque.dto.ProdutoRequest;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.ReceitaItemRequest;
import com.kavika.estoque.dto.RegistrarProducaoRequest;
import com.kavika.estoque.dto.RelatorioPeriodo;
import com.kavika.estoque.exception.NegocioException;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ProducaoServiceTest {

    @Autowired ProdutoService produtos;
    @Autowired ProducaoService producao;
    @Autowired EstoqueService estoque;
    @Autowired RelatorioService relatorios;
    @Autowired ExcelExportService excel;

    private ProdutoResponse insumo(String codigo, int saldo) {
        return produtos.criar(new ProdutoRequest(codigo, "Insumo " + codigo, TipoProduto.INSUMO, "un", 0, saldo, null));
    }

    private ProdutoResponse item(String codigo, List<ReceitaItemRequest> receita) {
        return produtos.criar(new ProdutoRequest(codigo, "Item " + codigo, TipoProduto.ITEM_CRIADO, "un", 0, 0, receita));
    }

    private RegistrarProducaoRequest producao(Long itemId, int qtd, Boolean somar, List<ConsumoRequest> usados) {
        return new RegistrarProducaoRequest(itemId, qtd, "João", null, null, somar, usados);
    }

    @Test
    void producaoBaixaInsumosESobeOItemCriado() {
        ProdutoResponse mao = insumo("MF", 100);
        ProdutoResponse parafuso = insumo("PAR", 500);
        ProdutoResponse suporte = item("SUP", null);

        LancamentoResponse l = producao.registrar(producao(suporte.id(), 10, true, List.of(
                new ConsumoRequest(mao.id(), 20), new ConsumoRequest(parafuso.id(), 40))));

        assertThat(l.totalInsumos()).isEqualTo(60);
        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(80);
        assertThat(produtos.obter(parafuso.id()).saldoAtual()).isEqualTo(460);
        assertThat(produtos.obter(suporte.id()).saldoAtual()).isEqualTo(10);
    }

    @Test
    void semSomarAoEstoqueApenasContabilizaProducao() {
        ProdutoResponse mao = insumo("MF2", 50);
        ProdutoResponse suporte = item("SUP2", null);

        producao.registrar(producao(suporte.id(), 5, false, List.of(new ConsumoRequest(mao.id(), 10))));

        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(40);
        assertThat(produtos.obter(suporte.id()).saldoAtual()).isZero();
        RelatorioPeriodo r = relatorios.gerar(LocalDate.now(), LocalDate.now());
        assertThat(r.totais().itensProduzidos()).isEqualTo(5);
    }

    @Test
    void receitaPadraoCalculaOConsumoQuandoNaoInformado() {
        ProdutoResponse mao = insumo("MF3", 100);
        ProdutoResponse suporte = item("SUP3", List.of(new ReceitaItemRequest(mao.id(), 2)));

        LancamentoResponse l = producao.registrar(producao(suporte.id(), 7, true, null));

        assertThat(l.itens()).singleElement().satisfies(c -> assertThat(c.quantidade()).isEqualTo(14));
        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(86);
    }

    @Test
    void saldoNegativoEPermitidoPorPadraoEFicaSinalizado() {
        ProdutoResponse mao = insumo("MF4", 3);
        ProdutoResponse suporte = item("SUP4", null);

        producao.registrar(producao(suporte.id(), 1, true, List.of(new ConsumoRequest(mao.id(), 5))));

        ProdutoResponse depois = produtos.obter(mao.id());
        assertThat(depois.saldoAtual()).isEqualTo(-2);
        assertThat(depois.situacao()).isEqualTo("NEGATIVO");
    }

    @Test
    void estornoDevolveInsumosERetiraItemCriado() {
        ProdutoResponse mao = insumo("MF5", 100);
        ProdutoResponse suporte = item("SUP5", null);
        LancamentoResponse l = producao.registrar(producao(suporte.id(), 10, true,
                List.of(new ConsumoRequest(mao.id(), 20))));

        LancamentoResponse estornado = producao.estornar(l.id(), "lançado em duplicidade");

        assertThat(estornado.status()).isEqualTo(StatusLancamento.ESTORNADO);
        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(100);
        assertThat(produtos.obter(suporte.id()).saldoAtual()).isZero();
        assertThatThrownBy(() -> producao.estornar(l.id(), "de novo")).isInstanceOf(NegocioException.class);
        RelatorioPeriodo r = relatorios.gerar(LocalDate.now(), LocalDate.now());
        assertThat(r.totais().estornados()).isEqualTo(1);
        assertThat(r.totais().itensProduzidos()).isZero();
    }

    @Test
    void validaRegrasDeNegocio() {
        ProdutoResponse mao = insumo("MF6", 10);
        ProdutoResponse suporte = item("SUP6", null);

        assertThatThrownBy(() -> producao.registrar(producao(mao.id(), 1, true, List.of(new ConsumoRequest(mao.id(), 1)))))
                .isInstanceOf(NegocioException.class).hasMessageContaining("insumo");
        assertThatThrownBy(() -> producao.registrar(producao(suporte.id(), 1, true, null)))
                .isInstanceOf(NegocioException.class).hasMessageContaining("receita");
        assertThatThrownBy(() -> produtos.criar(new ProdutoRequest("mf6", "Duplicado", TipoProduto.INSUMO, "un", 0, 0, null)))
                .isInstanceOf(NegocioException.class).hasMessageContaining("código");
    }

    @Test
    void movimentacoesManuaisEAjusteDeInventario() {
        ProdutoResponse mao = insumo("MF7", 10);

        estoque.registrarManual(new MovimentacaoRequest(mao.id(), TipoMovimentacao.ENTRADA, 40, "compra"));
        estoque.registrarManual(new MovimentacaoRequest(mao.id(), TipoMovimentacao.SAIDA, 15, "retirada"));
        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(35);

        var ajuste = estoque.registrarManual(new MovimentacaoRequest(mao.id(), TipoMovimentacao.AJUSTE, 30, null));
        assertThat(ajuste.delta()).isEqualTo(-5);
        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(30);

        assertThatThrownBy(() -> estoque.registrarManual(
                new MovimentacaoRequest(mao.id(), TipoMovimentacao.PRODUCAO, 1, null)))
                .isInstanceOf(NegocioException.class);
    }

    @Test
    void relatorioConsolidaEPlanilhaExcelEGeradaComTodasAsAbas() throws IOException {
        ProdutoResponse mao = insumo("MF8", 100);
        ProdutoResponse par = insumo("PAR8", 100);
        ProdutoResponse suporte = item("SUP8", null);
        producao.registrar(producao(suporte.id(), 10, true, List.of(new ConsumoRequest(mao.id(), 20),
                new ConsumoRequest(par.id(), 30))));
        producao.registrar(producao(suporte.id(), 5, true, List.of(new ConsumoRequest(mao.id(), 10))));

        RelatorioPeriodo r = relatorios.gerar(LocalDate.now(), LocalDate.now());

        assertThat(r.totais().lancamentosAtivos()).isEqualTo(2);
        assertThat(r.totais().itensProduzidos()).isEqualTo(15);
        assertThat(r.totais().insumosConsumidos()).isEqualTo(60);
        assertThat(r.producaoPorItem()).singleElement().satisfies(p -> assertThat(p.quantidade()).isEqualTo(15));
        assertThat(r.calculoPorItem()).hasSize(2);

        byte[] xlsx = excel.gerar(r);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(6);
            assertThat(wb.getSheet("Resumo")).isNotNull();
            assertThat(wb.getSheet("Cálculo por Item")).isNotNull();
            assertThat(wb.getSheet("Lançamentos").getLastRowNum()).isEqualTo(3); // cabeçalho + 2 + total
            assertThat(wb.getSheet("Detalhe de Insumos").getLastRowNum()).isEqualTo(3);
            assertThat(wb.getSheet("Estoque Atual").getLastRowNum()).isEqualTo(3);
            assertThat(wb.getSheet("Movimentações").getLastRowNum()).isEqualTo(7);
        }
    }
}
