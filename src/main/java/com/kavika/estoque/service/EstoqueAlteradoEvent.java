package com.kavika.estoque.service;

import java.time.LocalDateTime;

/** Publicado após qualquer alteração de estoque; dispara o backup automático (após o commit). */
public record EstoqueAlteradoEvent(LocalDateTime quando) {

    public static EstoqueAlteradoEvent agora() {
        return new EstoqueAlteradoEvent(LocalDateTime.now());
    }
}
