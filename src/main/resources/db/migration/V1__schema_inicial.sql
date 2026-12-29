-- Esquema inicial do Kavika Estoque (MySQL / MariaDB)

CREATE TABLE produto (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    codigo          VARCHAR(40)  NOT NULL,
    nome            VARCHAR(150) NOT NULL,
    tipo            VARCHAR(20)  NOT NULL,
    unidade         VARCHAR(20)  NOT NULL DEFAULT 'un',
    saldo_atual     INT          NOT NULL DEFAULT 0,
    estoque_minimo  INT          NOT NULL DEFAULT 0,
    ativo           BIT(1)       NOT NULL DEFAULT b'1',
    criado_em       DATETIME(6)  NOT NULL,
    versao          BIGINT       NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_produto_codigo UNIQUE (codigo),
    CONSTRAINT ck_produto_tipo CHECK (tipo IN ('INSUMO', 'ITEM_CRIADO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE INDEX idx_produto_tipo ON produto (tipo, ativo);

CREATE TABLE componente_receita (
    id                      BIGINT NOT NULL AUTO_INCREMENT,
    item_criado_id          BIGINT NOT NULL,
    insumo_id               BIGINT NOT NULL,
    quantidade_por_unidade  INT    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_receita_item   FOREIGN KEY (item_criado_id) REFERENCES produto (id),
    CONSTRAINT fk_receita_insumo FOREIGN KEY (insumo_id)      REFERENCES produto (id),
    CONSTRAINT ck_receita_qtd CHECK (quantidade_por_unidade > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE INDEX idx_receita_item ON componente_receita (item_criado_id);

CREATE TABLE lancamento_producao (
    id                    BIGINT       NOT NULL AUTO_INCREMENT,
    data_hora             DATETIME(6)  NOT NULL,
    item_criado_id        BIGINT       NOT NULL,
    quantidade            INT          NOT NULL,
    operador              VARCHAR(80)  NULL,
    observacao            VARCHAR(500) NULL,
    adicionou_ao_estoque  BIT(1)       NOT NULL DEFAULT b'1',
    status                VARCHAR(20)  NOT NULL DEFAULT 'ATIVO',
    estornado_em          DATETIME(6)  NULL,
    motivo_estorno        VARCHAR(300) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_lancamento_item FOREIGN KEY (item_criado_id) REFERENCES produto (id),
    CONSTRAINT ck_lancamento_qtd CHECK (quantidade > 0),
    CONSTRAINT ck_lancamento_status CHECK (status IN ('ATIVO', 'ESTORNADO'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE INDEX idx_lancamento_data ON lancamento_producao (data_hora);
CREATE INDEX idx_lancamento_item ON lancamento_producao (item_criado_id);

CREATE TABLE consumo_insumo (
    id             BIGINT NOT NULL AUTO_INCREMENT,
    lancamento_id  BIGINT NOT NULL,
    insumo_id      BIGINT NOT NULL,
    quantidade     INT    NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_consumo_lancamento FOREIGN KEY (lancamento_id) REFERENCES lancamento_producao (id),
    CONSTRAINT fk_consumo_insumo     FOREIGN KEY (insumo_id)      REFERENCES produto (id),
    CONSTRAINT ck_consumo_qtd CHECK (quantidade > 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE INDEX idx_consumo_lancamento ON consumo_insumo (lancamento_id);
CREATE INDEX idx_consumo_insumo ON consumo_insumo (insumo_id);

CREATE TABLE movimentacao (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    data_hora      DATETIME(6)  NOT NULL,
    produto_id     BIGINT       NOT NULL,
    tipo           VARCHAR(30)  NOT NULL,
    delta          INT          NOT NULL,
    saldo_apos     INT          NOT NULL,
    observacao     VARCHAR(500) NULL,
    lancamento_id  BIGINT       NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_mov_produto    FOREIGN KEY (produto_id)    REFERENCES produto (id),
    CONSTRAINT fk_mov_lancamento FOREIGN KEY (lancamento_id) REFERENCES lancamento_producao (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

CREATE INDEX idx_mov_data ON movimentacao (data_hora);
CREATE INDEX idx_mov_produto ON movimentacao (produto_id, data_hora);
CREATE INDEX idx_mov_lancamento ON movimentacao (lancamento_id);
