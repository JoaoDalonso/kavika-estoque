package com.kavika.estoque.service;

import com.kavika.estoque.domain.TipoProduto;
import com.kavika.estoque.dto.ConsumoRequest;
import com.kavika.estoque.dto.ProdutoRequest;
import com.kavika.estoque.dto.ProdutoResponse;
import com.kavika.estoque.dto.RegistrarProducaoRequest;
import com.kavika.estoque.exception.EstoqueInsuficienteException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "kavika.permitir-saldo-negativo=false")
@ActiveProfiles("test")
@Transactional
class SaldoNegativoBloqueadoTest {

    @Autowired ProdutoService produtos;
    @Autowired ProducaoService producao;

    @Test
    void bloqueiaProducaoSemSaldoQuandoConfigurado() {
        ProdutoResponse mao = produtos.criar(new ProdutoRequest("BL-MF", "Mão francesa", TipoProduto.INSUMO, "un", 0, 3, null));
        ProdutoResponse item = produtos.criar(new ProdutoRequest("BL-SUP", "Suporte", TipoProduto.ITEM_CRIADO, "un", 0, 0, null));

        assertThatThrownBy(() -> producao.registrar(new RegistrarProducaoRequest(item.id(), 1, "João", null, null, true,
                List.of(new ConsumoRequest(mao.id(), 5)))))
                .isInstanceOf(EstoqueInsuficienteException.class);

        assertThat(produtos.obter(mao.id()).saldoAtual()).isEqualTo(3);
    }
}
