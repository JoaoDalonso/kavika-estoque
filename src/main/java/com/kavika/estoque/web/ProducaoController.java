package com.kavika.estoque.web;

import com.kavika.estoque.dto.EstornoRequest;
import com.kavika.estoque.dto.LancamentoResponse;
import com.kavika.estoque.dto.RegistrarProducaoRequest;
import com.kavika.estoque.service.ProducaoService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/producoes")
public class ProducaoController {

    private final ProducaoService service;

    public ProducaoController(ProducaoService service) {
        this.service = service;
    }

    @GetMapping
    public List<LancamentoResponse> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {
        LocalDate hoje = LocalDate.now();
        return service.listar(inicio != null ? inicio : hoje, fim != null ? fim : hoje);
    }

    @GetMapping("/{id}")
    public LancamentoResponse obter(@PathVariable Long id) {
        return service.obter(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LancamentoResponse registrar(@Valid @RequestBody RegistrarProducaoRequest req) {
        return service.registrar(req);
    }

    @PostMapping("/{id}/estorno")
    public LancamentoResponse estornar(@PathVariable Long id, @Valid @RequestBody EstornoRequest req) {
        return service.estornar(id, req.motivo());
    }
}
