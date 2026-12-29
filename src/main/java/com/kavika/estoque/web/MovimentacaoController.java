package com.kavika.estoque.web;

import com.kavika.estoque.dto.MovimentacaoRequest;
import com.kavika.estoque.dto.MovimentacaoResponse;
import com.kavika.estoque.service.EstoqueService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/movimentacoes")
public class MovimentacaoController {

    private final EstoqueService service;

    public MovimentacaoController(EstoqueService service) {
        this.service = service;
    }

    @GetMapping
    public List<MovimentacaoResponse> listar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(required = false) Long produtoId) {
        LocalDate hoje = LocalDate.now();
        return service.listar(inicio != null ? inicio : hoje, fim != null ? fim : hoje, produtoId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MovimentacaoResponse registrar(@Valid @RequestBody MovimentacaoRequest req) {
        return service.registrarManual(req);
    }
}
