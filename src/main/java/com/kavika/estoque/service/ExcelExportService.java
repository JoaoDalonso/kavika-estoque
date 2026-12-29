package com.kavika.estoque.service;

import com.kavika.estoque.domain.StatusLancamento;
import com.kavika.estoque.dto.LancamentoResponse;
import com.kavika.estoque.dto.MovimentacaoResponse;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.RelatorioPeriodo;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/** Gera a planilha Excel (.xlsx) completa de um {@link RelatorioPeriodo}. */
@Service
public class ExcelExportService {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public byte[] gerar(RelatorioPeriodo r) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Estilos e = new Estilos(wb);
            resumo(wb, e, r);
            calculoPorItem(wb, e, r);
            lancamentos(wb, e, r);
            detalheInsumos(wb, e, r);
            estoqueAtual(wb, e, r);
            movimentacoes(wb, e, r);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException("Falha ao gerar a planilha Excel", ex);
        }
    }

    // ================================================================== abas

    private void resumo(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Resumo");
        larguras(s, 14, 38, 18, 18, 18, 14);
        int row = 0;

        Row titulo = s.createRow(row++);
        titulo.setHeightInPoints(28);
        celula(titulo, 0, "KAVIKA - Relatório de Estoque e Produção", e.titulo);
        s.addMergedRegion(new CellRangeAddress(0, 0, 0, 5));

        celula(s.createRow(row++), 0, "Período:", e.negrito);
        celula(s.getRow(row - 1), 1, r.inicio().format(DATA) + " a " + r.fim().format(DATA), e.texto);
        celula(s.createRow(row++), 0, "Gerado em:", e.negrito);
        celula(s.getRow(row - 1), 1, r.geradoEm().format(DATA_HORA), e.texto);
        row++;

        // ---- indicadores
        row = secao(s, e, row, "INDICADORES DO PERÍODO", 6);
        RelatorioPeriodo.Totais t = r.totais();
        Object[][] kpis = {
                {"Lançamentos de produção (ativos)", t.lancamentosAtivos()},
                {"Itens criados (total produzido)", t.itensProduzidos()},
                {"Insumos consumidos (total de peças)", t.insumosConsumidos()},
                {"Lançamentos estornados", t.estornados()},
                {"Entradas de estoque (peças recebidas)", t.entradas()},
                {"Saídas avulsas (peças retiradas)", t.saidasAvulsas()},
                {"Produtos em alerta (negativo/baixo) hoje", t.produtosEmAlerta()},
        };
        for (Object[] kpi : kpis) {
            Row linha = s.createRow(row++);
            celula(linha, 0, kpi[0], e.celula);
            s.addMergedRegion(new CellRangeAddress(row - 1, row - 1, 0, 1));
            celula(linha, 1, null, e.celula);
            celula(linha, 2, kpi[1], e.inteiroNegrito);
        }
        row++;

        // ---- produção por item
        row = secao(s, e, row, "PRODUÇÃO POR ITEM CRIADO", 6);
        cabecalho(s, e, row++, "Código", "Item criado", "Qtd produzida", "Nº lançamentos");
        int ini = row;
        for (RelatorioPeriodo.ProducaoPorItem p : r.producaoPorItem()) {
            Row linha = s.createRow(row++);
            celula(linha, 0, p.codigo(), e.celula);
            celula(linha, 1, p.nome(), e.celula);
            celula(linha, 2, p.quantidade(), e.inteiro);
            celula(linha, 3, p.lancamentos(), e.inteiro);
        }
        totais(s, e, row++, ini, 2, 3, "TOTAL");
        row++;

        // ---- consumo por insumo
        row = secao(s, e, row, "CONSUMO POR INSUMO", 6);
        cabecalho(s, e, row++, "Código", "Insumo", "Unidade", "Qtd consumida", "Saldo atual");
        ini = row;
        for (RelatorioPeriodo.ConsumoPorInsumo c : r.consumoPorInsumo()) {
            Row linha = s.createRow(row++);
            celula(linha, 0, c.codigo(), e.celula);
            celula(linha, 1, c.nome(), e.celula);
            celula(linha, 2, c.unidade(), e.celula);
            celula(linha, 3, c.quantidade(), e.inteiro);
            celula(linha, 4, c.saldoAtual(), c.saldoAtual() < 0 ? e.inteiroAlerta : e.inteiro);
        }
        totais(s, e, row++, ini, 3, 3, "TOTAL");
        row++;

        // ---- fechamento por dia
        row = secao(s, e, row, "FECHAMENTO POR DIA", 6);
        cabecalho(s, e, row++, "Data", "Dia da semana", "Lançamentos", "Itens produzidos", "Insumos consumidos");
        ini = row;
        for (RelatorioPeriodo.FechamentoDia d : r.porDia()) {
            Row linha = s.createRow(row++);
            celula(linha, 0, d.data(), e.data);
            celula(linha, 1, nomeDia(d.data()), e.celula);
            celula(linha, 2, d.lancamentos(), e.inteiro);
            celula(linha, 3, d.itensProduzidos(), e.inteiro);
            celula(linha, 4, d.insumosConsumidos(), e.inteiro);
        }
        totais(s, e, row, ini, 2, 4, "TOTAL");
    }

    private void calculoPorItem(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Cálculo por Item");
        larguras(s, 14, 34, 16, 14, 34, 16, 22);
        cabecalho(s, e, 0, "Cód. item", "Item criado", "Qtd produzida", "Cód. insumo", "Insumo",
                "Qtd consumida", "Consumo por unidade");
        int row = 1;
        for (RelatorioPeriodo.CalculoItemInsumo c : r.calculoPorItem()) {
            Row linha = s.createRow(row++);
            celula(linha, 0, c.itemCodigo(), e.celula);
            celula(linha, 1, c.itemNome(), e.celula);
            celula(linha, 2, c.itemProduzido(), e.inteiro);
            celula(linha, 3, c.insumoCodigo(), e.celula);
            celula(linha, 4, c.insumoNome(), e.celula);
            celula(linha, 5, c.insumoConsumido(), e.inteiro);
            int excel = row; // linha 1-based
            linha.createCell(6).setCellFormula("IFERROR(F" + excel + "/C" + excel + ",0)");
            linha.getCell(6).setCellStyle(e.decimal);
        }
        acabamento(s, 0, row, 7);
    }

    private void lancamentos(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Lançamentos");
        larguras(s, 10, 13, 9, 32, 16, 18, 13, 14, 50, 14, 40);
        cabecalho(s, e, 0, "Nº", "Data", "Hora", "Item criado", "Qtd produzida", "Operador", "Status",
                "Soma ao estoque", "Insumos usados", "Total insumos", "Observação / motivo do estorno");
        List<LancamentoResponse> lista = cronologica(r.lancamentos());
        int row = 1;
        for (LancamentoResponse l : lista) {
            boolean estornado = l.status() == StatusLancamento.ESTORNADO;
            Row linha = s.createRow(row++);
            celula(linha, 0, l.id(), e.inteiro);
            celula(linha, 1, l.dataHora().toLocalDate(), e.data);
            celula(linha, 2, l.dataHora().toLocalTime().withSecond(0).withNano(0).format(DateTimeFormatter.ofPattern("HH:mm")), e.centro);
            celula(linha, 3, l.itemCriadoNome(), e.celula);
            celula(linha, 4, l.quantidade(), e.inteiro);
            celula(linha, 5, l.operador(), e.celula);
            celula(linha, 6, l.status().getDescricao(), estornado ? e.alerta : e.ok);
            celula(linha, 7, l.adicionouAoEstoque() ? "Sim" : "Não", e.centro);
            celula(linha, 8, l.itens().stream()
                    .map(c -> c.insumoNome() + " x" + c.quantidade())
                    .collect(Collectors.joining("; ")), e.celula);
            celula(linha, 9, l.totalInsumos(), e.inteiro);
            String obs = estornado
                    ? "ESTORNADO em " + l.estornadoEm().format(DATA_HORA) + ": " + l.motivoEstorno()
                    + (l.observacao() == null ? "" : " | " + l.observacao())
                    : l.observacao();
            celula(linha, 10, obs, e.celula);
        }
        if (!lista.isEmpty()) {
            Row total = s.createRow(row);
            int fim = row; // última linha de dados (1-based)
            celula(total, 0, "TOTAL (somente ativos)", e.total);
            for (int c = 1; c <= 10; c++) {
                celula(total, c, null, e.total);
            }
            s.addMergedRegion(new CellRangeAddress(row, row, 0, 3));
            total.createCell(4).setCellFormula("SUMIF(G2:G" + fim + ",\"Ativo\",E2:E" + fim + ")");
            total.getCell(4).setCellStyle(e.totalInteiro);
            total.createCell(9).setCellFormula("SUMIF(G2:G" + fim + ",\"Ativo\",J2:J" + fim + ")");
            total.getCell(9).setCellStyle(e.totalInteiro);
        }
        acabamento(s, 0, lista.size() + 1, 11);
    }

    private void detalheInsumos(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Detalhe de Insumos");
        larguras(s, 10, 13, 9, 32, 16, 14, 34, 14, 13);
        cabecalho(s, e, 0, "Lanç. Nº", "Data", "Hora", "Item criado", "Qtd produzida", "Cód. insumo",
                "Insumo", "Qtd usada", "Status");
        int row = 1;
        for (LancamentoResponse l : cronologica(r.lancamentos())) {
            boolean estornado = l.status() == StatusLancamento.ESTORNADO;
            for (LancamentoResponse.Consumo c : l.itens()) {
                Row linha = s.createRow(row++);
                celula(linha, 0, l.id(), e.inteiro);
                celula(linha, 1, l.dataHora().toLocalDate(), e.data);
                celula(linha, 2, l.dataHora().format(DateTimeFormatter.ofPattern("HH:mm")), e.centro);
                celula(linha, 3, l.itemCriadoNome(), e.celula);
                celula(linha, 4, l.quantidade(), e.inteiro);
                celula(linha, 5, c.insumoCodigo(), e.celula);
                celula(linha, 6, c.insumoNome(), e.celula);
                celula(linha, 7, c.quantidade(), e.inteiro);
                celula(linha, 8, l.status().getDescricao(), estornado ? e.alerta : e.ok);
            }
        }
        acabamento(s, 0, row, 9);
    }

    private void estoqueAtual(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Estoque Atual");
        larguras(s, 14, 40, 14, 10, 12, 14, 14, 10);
        cabecalho(s, e, 0, "Código", "Produto", "Tipo", "Unidade", "Saldo atual", "Estoque mínimo", "Situação",
                "Ativo");
        int row = 1;
        for (ProdutoResponse p : r.estoque()) {
            Row linha = s.createRow(row++);
            celula(linha, 0, p.codigo(), e.celula);
            celula(linha, 1, p.nome(), e.celula);
            celula(linha, 2, p.tipoDescricao(), e.celula);
            celula(linha, 3, p.unidade(), e.centro);
            celula(linha, 4, p.saldoAtual(), "NEGATIVO".equals(p.situacao()) ? e.inteiroAlerta : e.inteiro);
            celula(linha, 5, p.estoqueMinimo(), e.inteiro);
            CellStyle st = switch (p.situacao()) {
                case "NEGATIVO" -> e.alerta;
                case "BAIXO" -> e.aviso;
                default -> e.ok;
            };
            celula(linha, 6, switch (p.situacao()) {
                case "NEGATIVO" -> "Saldo negativo";
                case "BAIXO" -> "Estoque baixo";
                default -> "OK";
            }, st);
            celula(linha, 7, p.ativo() ? "Sim" : "Não", e.centro);
        }
        acabamento(s, 0, row, 8);
    }

    private void movimentacoes(Workbook wb, Estilos e, RelatorioPeriodo r) {
        Sheet s = wb.createSheet("Movimentações");
        larguras(s, 13, 9, 14, 36, 26, 12, 12, 12, 60);
        cabecalho(s, e, 0, "Data", "Hora", "Código", "Produto", "Tipo", "Variação", "Saldo após", "Lanç. Nº",
                "Observação");
        List<MovimentacaoResponse> lista = new ArrayList<>(r.movimentacoes());
        Collections.reverse(lista);
        int row = 1;
        for (MovimentacaoResponse m : lista) {
            Row linha = s.createRow(row++);
            celula(linha, 0, m.dataHora().toLocalDate(), e.data);
            celula(linha, 1, m.dataHora().format(DateTimeFormatter.ofPattern("HH:mm")), e.centro);
            celula(linha, 2, m.produtoCodigo(), e.celula);
            celula(linha, 3, m.produtoNome(), e.celula);
            celula(linha, 4, m.tipoDescricao(), e.celula);
            celula(linha, 5, m.delta(), m.delta() < 0 ? e.variacaoNegativa : e.variacaoPositiva);
            celula(linha, 6, m.saldoApos(), m.saldoApos() < 0 ? e.inteiroAlerta : e.inteiro);
            celula(linha, 7, m.lancamentoId(), e.inteiro);
            celula(linha, 8, m.observacao(), e.celula);
        }
        acabamento(s, 0, row, 9);
    }

    // ================================================================== utilitários

    private static List<LancamentoResponse> cronologica(List<LancamentoResponse> lista) {
        List<LancamentoResponse> copia = new ArrayList<>(lista);
        Collections.reverse(copia);
        return copia;
    }

    private static String nomeDia(LocalDate data) {
        return switch (data.getDayOfWeek()) {
            case MONDAY -> "Segunda-feira";
            case TUESDAY -> "Terça-feira";
            case WEDNESDAY -> "Quarta-feira";
            case THURSDAY -> "Quinta-feira";
            case FRIDAY -> "Sexta-feira";
            case SATURDAY -> "Sábado";
            case SUNDAY -> "Domingo";
        };
    }

    private static void larguras(Sheet s, int... caracteres) {
        for (int i = 0; i < caracteres.length; i++) {
            s.setColumnWidth(i, caracteres[i] * 256);
        }
    }

    private static int secao(Sheet s, Estilos e, int row, String texto, int colunas) {
        Row linha = s.createRow(row);
        celula(linha, 0, texto, e.secao);
        for (int c = 1; c < colunas; c++) {
            celula(linha, c, null, e.secao);
        }
        s.addMergedRegion(new CellRangeAddress(row, row, 0, colunas - 1));
        return row + 1;
    }

    private static void cabecalho(Sheet s, Estilos e, int row, String... titulos) {
        Row linha = s.createRow(row);
        linha.setHeightInPoints(22);
        for (int i = 0; i < titulos.length; i++) {
            celula(linha, i, titulos[i], e.cabecalho);
        }
    }

    /** Linha de totais com fórmulas SUM nas colunas [de, ate] sobre as linhas de dados que começam em {@code ini}. */
    private static void totais(Sheet s, Estilos e, int row, int ini, int de, int ate, String rotulo) {
        Row linha = s.createRow(row);
        celula(linha, 0, rotulo, e.total);
        for (int c = 1; c <= ate; c++) {
            celula(linha, c, null, e.total);
        }
        for (int c = de; c <= ate; c++) {
            String col = CellReference.convertNumToColString(c);
            Cell cell = linha.getCell(c);
            if (row > ini) {
                cell.setCellFormula("SUM(" + col + (ini + 1) + ":" + col + row + ")");
            } else {
                cell.setCellValue(0);
            }
            cell.setCellStyle(e.totalInteiro);
        }
    }

    private static void acabamento(Sheet s, int linhaCabecalho, int proximaLinha, int colunas) {
        s.createFreezePane(0, linhaCabecalho + 1);
        if (proximaLinha > linhaCabecalho + 1) {
            s.setAutoFilter(new CellRangeAddress(linhaCabecalho, proximaLinha - 1, 0, colunas - 1));
        }
    }

    private static void celula(Row row, int col, Object valor, CellStyle estilo) {
        Cell cell = row.getCell(col) != null ? row.getCell(col) : row.createCell(col);
        switch (valor) {
            case null -> { /* célula vazia, só com estilo */ }
            case Integer i -> cell.setCellValue(i);
            case Long l -> cell.setCellValue(l);
            case Double d -> cell.setCellValue(d);
            case LocalDate d -> cell.setCellValue(d);
            case LocalDateTime d -> cell.setCellValue(d);
            default -> cell.setCellValue(valor.toString());
        }
        cell.setCellStyle(estilo);
    }

    // ================================================================== estilos

    private static final class Estilos {
        final CellStyle titulo;
        final CellStyle secao;
        final CellStyle cabecalho;
        final CellStyle celula;
        final CellStyle centro;
        final CellStyle texto;
        final CellStyle negrito;
        final CellStyle inteiro;
        final CellStyle inteiroNegrito;
        final CellStyle inteiroAlerta;
        final CellStyle decimal;
        final CellStyle data;
        final CellStyle total;
        final CellStyle totalInteiro;
        final CellStyle ok;
        final CellStyle aviso;
        final CellStyle alerta;
        final CellStyle variacaoPositiva;
        final CellStyle variacaoNegativa;

        Estilos(Workbook wb) {
            Font fonteNegrito = fonte(wb, true, IndexedColors.BLACK, 11);
            Font fonteBranca = fonte(wb, true, IndexedColors.WHITE, 11);
            Font fonteTitulo = fonte(wb, true, IndexedColors.DARK_BLUE, 18);
            Font fonteVermelha = fonte(wb, true, IndexedColors.DARK_RED, 11);
            Font fonteVerde = fonte(wb, true, IndexedColors.GREEN, 11);

            titulo = novo(wb, fonteTitulo, null, false, HorizontalAlignment.LEFT);
            texto = novo(wb, fonte(wb, false, IndexedColors.BLACK, 11), null, false, HorizontalAlignment.LEFT);
            negrito = novo(wb, fonteNegrito, null, false, HorizontalAlignment.LEFT);
            secao = novo(wb, fonteBranca, IndexedColors.GREY_80_PERCENT, false, HorizontalAlignment.LEFT);
            cabecalho = novo(wb, fonteBranca, IndexedColors.DARK_BLUE, true, HorizontalAlignment.CENTER);
            celula = novo(wb, null, null, true, HorizontalAlignment.LEFT);
            centro = novo(wb, null, null, true, HorizontalAlignment.CENTER);

            inteiro = novo(wb, null, null, true, HorizontalAlignment.RIGHT);
            inteiro.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
            inteiroNegrito = novo(wb, fonteNegrito, IndexedColors.LIGHT_CORNFLOWER_BLUE, true, HorizontalAlignment.RIGHT);
            inteiroNegrito.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
            inteiroAlerta = novo(wb, fonteVermelha, IndexedColors.ROSE, true, HorizontalAlignment.RIGHT);
            inteiroAlerta.setDataFormat(wb.createDataFormat().getFormat("#,##0"));
            decimal = novo(wb, null, null, true, HorizontalAlignment.RIGHT);
            decimal.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
            data = novo(wb, null, null, true, HorizontalAlignment.CENTER);
            data.setDataFormat(wb.createDataFormat().getFormat("dd/mm/yyyy"));

            total = novo(wb, fonteNegrito, IndexedColors.GREY_25_PERCENT, true, HorizontalAlignment.LEFT);
            totalInteiro = novo(wb, fonteNegrito, IndexedColors.GREY_25_PERCENT, true, HorizontalAlignment.RIGHT);
            totalInteiro.setDataFormat(wb.createDataFormat().getFormat("#,##0"));

            ok = novo(wb, fonteVerde, IndexedColors.LIGHT_GREEN, true, HorizontalAlignment.CENTER);
            aviso = novo(wb, fonteNegrito, IndexedColors.LIGHT_YELLOW, true, HorizontalAlignment.CENTER);
            alerta = novo(wb, fonteVermelha, IndexedColors.ROSE, true, HorizontalAlignment.CENTER);

            variacaoPositiva = novo(wb, fonteVerde, null, true, HorizontalAlignment.RIGHT);
            variacaoPositiva.setDataFormat(wb.createDataFormat().getFormat("+#,##0;-#,##0;0"));
            variacaoNegativa = novo(wb, fonteVermelha, null, true, HorizontalAlignment.RIGHT);
            variacaoNegativa.setDataFormat(wb.createDataFormat().getFormat("+#,##0;-#,##0;0"));
        }

        private static Font fonte(Workbook wb, boolean negrito, IndexedColors cor, int tamanho) {
            Font f = wb.createFont();
            f.setBold(negrito);
            f.setColor(cor.getIndex());
            f.setFontHeightInPoints((short) tamanho);
            return f;
        }

        private static CellStyle novo(Workbook wb, Font fonte, IndexedColors fundo, boolean borda,
                                      HorizontalAlignment alinhamento) {
            CellStyle st = wb.createCellStyle();
            if (fonte != null) {
                st.setFont(fonte);
            }
            if (fundo != null) {
                st.setFillForegroundColor(fundo.getIndex());
                st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            }
            if (borda) {
                st.setBorderBottom(BorderStyle.THIN);
                st.setBorderTop(BorderStyle.THIN);
                st.setBorderLeft(BorderStyle.THIN);
                st.setBorderRight(BorderStyle.THIN);
            }
            st.setAlignment(alinhamento);
            st.setVerticalAlignment(VerticalAlignment.CENTER);
            return st;
        }
    }
}
