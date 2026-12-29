package com.kavika.estoque.service;

import com.kavika.estoque.domain.TipoProduto;
import com.kavika.estoque.dto.ConsumoRequest;
import com.kavika.estoque.dto.ProdutoRequest;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.ReceitaItemRequest;
import com.kavika.estoque.dto.RegistrarProducaoRequest;
import com.kavika.estoque.dto.SnapshotBackup;
import com.kavika.estoque.repository.LancamentoRepository;
import com.kavika.estoque.repository.MovimentacaoRepository;
import com.kavika.estoque.repository.ProdutoRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BackupServiceTest {

    @Autowired BackupService backup;
    @Autowired ProdutoService produtos;
    @Autowired ProducaoService producao;
    @Autowired ProdutoRepository produtoRepo;
    @Autowired LancamentoRepository lancamentoRepo;
    @Autowired MovimentacaoRepository movimentacaoRepo;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;

    @Test
    void snapshotPodeSerSerializadoERestauradoEmBancoVazio() throws IOException {
        ProdutoResponse mao = produtos.criar(new ProdutoRequest("BK-MF", "Mão francesa", TipoProduto.INSUMO, "un", 5, 100, null));
        ProdutoResponse item = produtos.criar(new ProdutoRequest("BK-SUP", "Suporte", TipoProduto.ITEM_CRIADO, "un", 0, 0,
                List.of(new ReceitaItemRequest(mao.id(), 2))));
        var l1 = producao.registrar(new RegistrarProducaoRequest(item.id(), 10, "João", "obs", null, true,
                List.of(new ConsumoRequest(mao.id(), 20))));
        producao.registrar(new RegistrarProducaoRequest(item.id(), 3, "Maria", null, null, true, null));
        producao.estornar(l1.id(), "teste");

        SnapshotBackup original = backup.snapshotAtual();
        byte[] json = new com.fasterxml.jackson.databind.ObjectMapper()
                .findAndRegisterModules().writeValueAsBytes(original);
        SnapshotBackup lido = backup.ler(json);
        assertThat(lido.produtos()).hasSize(2);

        // esvazia o banco (tudo dentro da transação do teste) e restaura
        produtoRepo.flush();
        for (String tabela : List.of("movimentacao", "consumo_insumo", "lancamento_producao",
                "componente_receita", "produto")) {
            jdbc.update("delete from " + tabela);
        }
        em.clear();
        assertThat(backup.bancoVazio()).isTrue();

        var resultado = backup.restaurar(lido);

        assertThat(resultado.produtos()).isEqualTo(2);
        assertThat(resultado.lancamentos()).isEqualTo(2);
        assertThat(resultado.movimentacoes()).isEqualTo(original.movimentacoes().size());
        SnapshotBackup depois = backup.snapshotAtual();
        assertThat(depois.produtos()).usingRecursiveComparison().ignoringFields("criadoEm")
                .isEqualTo(original.produtos());
        assertThat(depois.lancamentos()).hasSize(2);
    }
}
