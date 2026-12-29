package com.kavika.estoque.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ApiTest {

    @Autowired MockMvc mvc;

    @Test
    void fluxoCompletoPelaApi() throws Exception {
        mvc.perform(post("/api/produtos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"API-MF\",\"nome\":\"Mão francesa\",\"tipo\":\"INSUMO\",\"saldoInicial\":50}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.saldoAtual").value(50));

        mvc.perform(get("/api/produtos").param("busca", "mão"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo").value("API-MF"));

        mvc.perform(get("/api/relatorios/excel"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
    }

    @Test
    void validacaoRetorna400EmPortugues() throws Exception {
        mvc.perform(post("/api/produtos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"\",\"nome\":\"X\",\"tipo\":\"INSUMO\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").exists());
    }

    @Test
    void itemInexistenteRetorna404() throws Exception {
        mvc.perform(post("/api/producoes").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemCriadoId\":999999,\"quantidade\":1}"))
                .andExpect(status().isNotFound());
    }
}
