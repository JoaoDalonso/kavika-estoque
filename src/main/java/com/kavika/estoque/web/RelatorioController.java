package com.kavika.estoque.web;

import com.kavika.estoque.dto.RelatorioPeriodo;
import com.kavika.estoque.service.ExcelExportService;
import com.kavika.estoque.service.RelatorioService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/relatorios")
public class RelatorioController {

    static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final RelatorioService relatorios;
    private final ExcelExportService excel;

    public RelatorioController(RelatorioService relatorios, ExcelExportService excel) {
        this.relatorios = relatorios;
        this.excel = excel;
    }

    @GetMapping("/periodo")
    public RelatorioPeriodo periodo(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        LocalDate hoje = LocalDate.now();
        return relatorios.gerar(inicio != null ? inicio : hoje, fim != null ? fim : hoje);
    }

    @GetMapping("/excel")
    public ResponseEntity<byte[]> excel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        LocalDate hoje = LocalDate.now();
        LocalDate de = inicio != null ? inicio : hoje;
        LocalDate ate = fim != null ? fim : de;
        byte[] planilha = excel.gerar(relatorios.gerar(de, ate));
        String nome = de.equals(ate)
                ? "kavika-relatorio-" + de + ".xlsx"
                : "kavika-relatorio-" + de + "_a_" + ate + ".xlsx";
        return ResponseEntity.ok()
                .contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(nome, StandardCharsets.UTF_8).build().toString())
                .body(planilha);
    }
}
