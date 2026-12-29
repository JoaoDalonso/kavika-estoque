package com.kavika.estoque.repository;

import com.kavika.estoque.domain.Produto;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ProdutoRepository extends JpaRepository<Produto, Long> {

    boolean existsByCodigoIgnoreCase(String codigo);

    Optional<Produto> findByCodigoIgnoreCase(String codigo);

    @EntityGraph(attributePaths = {"receita", "receita.insumo"})
    @Query("select p from Produto p order by p.nome")
    List<Produto> listarTodosComReceita();

    @EntityGraph(attributePaths = {"receita", "receita.insumo"})
    @Query("select p from Produto p where p.id = :id")
    Optional<Produto> buscarComReceita(Long id);
}
