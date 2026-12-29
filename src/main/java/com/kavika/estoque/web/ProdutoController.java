package com.kavika.estoque.web;

import com.kavika.estoque.domain.TipoProduto;
import com.kavika.estoque.dto.ProdutoRequest;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.service.ProdutoService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/produtos")
public class ProdutoController {

    private final ProdutoService service;

    public ProdutoController(ProdutoService service) {
        this.service = service;
    }

    @GetMapping
    public List<ProdutoResponse> listar(@RequestParam(required = false) TipoProduto tipo,
                                        @RequestParam(required = false) String busca,
                                        @RequestParam(defaultValue = "false") boolean incluirInativos) {
        return service.listar(tipo, busca, incluirInativos);
    }

    @GetMapping("/{id}")
    public ProdutoResponse obter(@PathVariable Long id) {
        return service.obter(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProdutoResponse criar(@Valid @RequestBody ProdutoRequest req) {
        return service.criar(req);
    }

    @PutMapping("/{id}")
    public ProdutoResponse atualizar(@PathVariable Long id, @Valid @RequestBody ProdutoRequest req) {
        return service.atualizar(id, req);
    }

    @PatchMapping("/{id}/ativo")
    public ProdutoResponse alterarAtivo(@PathVariable Long id, @RequestParam boolean valor) {
        return service.alterarAtivo(id, valor);
    }
}
