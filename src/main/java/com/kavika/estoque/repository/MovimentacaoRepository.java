package com.kavika.estoque.repository;

import com.kavika.estoque.domain.Movimentacao;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

public interface MovimentacaoRepository extends JpaRepository<Movimentacao, Long> {

    @EntityGraph(attributePaths = {"produto"})
    @Query("select m from Movimentacao m where m.dataHora >= :de and m.dataHora < :ate "
            + "order by m.dataHora desc, m.id desc")
    List<Movimentacao> buscarPeriodo(LocalDateTime de, LocalDateTime ate);

    @EntityGraph(attributePaths = {"produto"})
    @Query("select m from Movimentacao m where m.produto.id = :produtoId and m.dataHora >= :de and m.dataHora < :ate "
            + "order by m.dataHora desc, m.id desc")
    List<Movimentacao> buscarPeriodoDoProduto(Long produtoId, LocalDateTime de, LocalDateTime ate);

    @EntityGraph(attributePaths = {"produto", "lancamento"})
    @Query("select m from Movimentacao m order by m.id")
    List<Movimentacao> listarTodas();

    boolean existsByProdutoId(Long produtoId);
}
