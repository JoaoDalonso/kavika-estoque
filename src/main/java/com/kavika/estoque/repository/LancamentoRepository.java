package com.kavika.estoque.repository;

import com.kavika.estoque.domain.LancamentoProducao;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface LancamentoRepository extends JpaRepository<LancamentoProducao, Long> {

    @EntityGraph(attributePaths = {"itemCriado", "itens", "itens.insumo"})
    @Query("select l from LancamentoProducao l where l.dataHora >= :de and l.dataHora < :ate "
            + "order by l.dataHora desc, l.id desc")
    List<LancamentoProducao> buscarPeriodo(LocalDateTime de, LocalDateTime ate);

    @EntityGraph(attributePaths = {"itemCriado", "itens", "itens.insumo"})
    @Query("select l from LancamentoProducao l where l.id = :id")
    Optional<LancamentoProducao> buscarCompleto(Long id);

    @EntityGraph(attributePaths = {"itemCriado", "itens", "itens.insumo"})
    @Query("select l from LancamentoProducao l order by l.id")
    List<LancamentoProducao> listarTodos();
}
