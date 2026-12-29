package com.kavika.estoque.config;

import org.junit.jupiter.api.Test;

import java.net.ServerSocket;

import static org.assertj.core.api.Assertions.assertThat;

class BancoLocalBootstrapTest {

    @Test
    void reconheceApenasHostsLocais() {
        assertThat(BancoLocalBootstrap.ehHostLocal("localhost")).isTrue();
        assertThat(BancoLocalBootstrap.ehHostLocal("127.0.0.1")).isTrue();
        assertThat(BancoLocalBootstrap.ehHostLocal("::1")).isTrue();
        assertThat(BancoLocalBootstrap.ehHostLocal("db.exemplo.com")).isFalse();
        assertThat(BancoLocalBootstrap.ehHostLocal(null)).isFalse();
    }

    @Test
    void detectaPortaAbertaEFechada() throws Exception {
        int portaLivre;
        try (ServerSocket ss = new ServerSocket(0)) {
            portaLivre = ss.getLocalPort();
            assertThat(BancoLocalBootstrap.portaAberta("127.0.0.1", portaLivre, 300)).isTrue();
        }
        assertThat(BancoLocalBootstrap.portaAberta("127.0.0.1", portaLivre, 200)).isFalse();
    }
}
