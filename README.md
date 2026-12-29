# Kavika Estoque

Sistema **local** de controle de estoque e produção diária da Kavika.
O operador lança *"criei N do item X e usei estas peças"*; o sistema baixa os insumos, sobe o item criado,
fecha o dia e gera a **planilha Excel completa**.

- **Back-end:** Java 21 · Spring Boot 3.5 (Web, Data JPA, Validation) · Flyway · MySQL · Apache POI
- **Front-end:** HTML/CSS/JavaScript puro, servido pelo próprio Spring (sem Node, sem build)
- **Dados:** MySQL local (disco do computador) **+ backup automático em arquivos no HD**

## Como a persistência funciona (nada some ao limpar o navegador)

| Camada | Onde fica | Apagar histórico/cache do navegador afeta? |
|---|---|---|
| Banco MySQL `kavika_estoque` | disco do computador (pasta de dados do MySQL) | **Não** |
| Backup automático JSON + planilhas | `%USERPROFILE%\KavikaEstoque\` | **Não** |
| Navegador (localStorage) | apenas nome do operador e rascunho do formulário | só perde o rascunho |

- A cada lançamento/movimentação, ~3 s depois, o sistema grava `backup\kavika-ultimo.json`, um snapshot do dia
  (`backup\snapshots\`) e a planilha do dia (`relatorios\relatorio-AAAA-MM-DD.xlsx`). À 23:55 grava também
  `relatorios\relatorio-completo.xlsx` (todo o histórico). Arquivos diários com mais de 90 dias são removidos.
- **Restauração automática:** se o banco estiver vazio ao iniciar e existir `kavika-ultimo.json`, os dados voltam sozinhos.
- Também dá para baixar/restaurar o JSON pela tela *Relatórios e backup*.

## Como o cálculo funciona

Ao registrar uma produção de **N × Item** com os insumos `{A: a, B: b}`:

1. cada insumo é debitado (`saldo − quantidade`) → movimentação `CONSUMO_PRODUCAO`;
2. o item criado é creditado (`saldo + N`) → movimentação `PRODUCAO` (opcional: desmarque *"Somar o item criado ao estoque"*
   para só contabilizar a produção do dia);
3. tudo é gravado em um razão imutável (`movimentacao`) com o saldo após cada operação;
4. **Estorno** cancela o lançamento e gera os movimentos inversos (nada é apagado).

Se o item tiver **receita padrão** (insumos por unidade), a tela já preenche `receita × quantidade`, e a quantidade
real usada pode ser ajustada. Entradas (compras), saídas avulsas e contagem de inventário são feitas na aba *Estoque*.

Por padrão o sistema **aceita saldo negativo** (a produção não para; o produto fica em vermelho como alerta).
Para bloquear: `KAVIKA_SALDO_NEGATIVO=false`.

## Planilha Excel (.xlsx)

Aba *Relatórios e backup* → período → **Baixar planilha Excel** (ou `GET /api/relatorios/excel?inicio=&fim=`):

| Aba | Conteúdo |
|---|---|
| Resumo | indicadores, produção por item, consumo por insumo, fechamento por dia (totais com fórmulas) |
| Cálculo por Item | por item criado: produzido × consumido de cada insumo e **consumo por unidade** |
| Lançamentos | um lançamento por linha (operador, status, insumos usados, total com `SUMIF`) |
| Detalhe de Insumos | uma linha por insumo de cada lançamento |
| Estoque Atual | saldo, mínimo e situação (OK / baixo / negativo) |
| Movimentações | razão completo com saldo após cada movimento |

## Executando

Pré-requisitos: **MySQL** (XAMPP, MySQL Server ou `docker compose up -d`). O banco `kavika_estoque` e as tabelas são criados automaticamente (Flyway).

### Opção 1 — Download pronto / Executável local (duplo clique)

- **Portal e download no GitHub Pages:** https://joaodalonso.github.io/kavika-estoque/
- **Release portátil (Windows, Java 21 embutido):** baixe `KavikaEstoque-Portatil-Windows.zip` em [GitHub Releases](https://github.com/JoaoDalonso/kavika-estoque/releases), extraia e execute `KavikaEstoque.exe` (não precisa instalar Java).
- **`KavikaEstoque.exe`** (na raiz do projeto): inicia o sistema com Java 21 da máquina.
- **`dist\KavikaEstoque\KavikaEstoque.exe`** (pacote portátil gerado localmente): funciona mesmo em outro computador Windows sem Java instalado.

Ambos ligam o MySQL do XAMPP automaticamente (se estiver instalado e parado), iniciam o sistema, abrem `http://localhost:8085` no navegador e encerram com segurança ao fechar a janela.

Para gerar novamente os executáveis após alterar o código:

```bat
gerar-executavel.bat
```

### Opção 2 — Linha de comando / `.bat`

```bat
mvnw.cmd clean package
iniciar.bat
```

O servidor só aceita conexões da própria máquina (`127.0.0.1`).

### Configuração (variáveis de ambiente opcionais)

| Variável | Padrão |
|---|---|
| `KAVIKA_DB_HOST` / `KAVIKA_DB_PORT` / `KAVIKA_DB_NAME` | `localhost` / `3306` / `kavika_estoque` |
| `KAVIKA_DB_USER` / `KAVIKA_DB_PASSWORD` | `root` / *(vazio)* |
| `KAVIKA_PORT` | `8085` |
| `KAVIKA_BIND` | `127.0.0.1` (use `0.0.0.0` para acessar de outros aparelhos da rede) |
| `KAVIKA_DATA_DIR` | `%USERPROFILE%\KavikaEstoque` |
| `KAVIKA_SALDO_NEGATIVO` | `true` |
| `KAVIKA_ABRIR_NAVEGADOR` | `true` |

> O sistema não tem login (uso local em um único computador). Se for expor na rede, coloque autenticação antes.

## Arquitetura (orientada a objetos)

```
com.kavika.estoque
├── domain      Produto (regras de saldo), ComponenteReceita, LancamentoProducao, ConsumoInsumo, Movimentacao + enums
├── repository  Spring Data JPA
├── service     ProdutoService, EstoqueService (único ponto que altera saldo), ProducaoService,
│               RelatorioService, ExcelExportService, BackupService, RestauracaoAutomatica
├── dto         records de entrada/saída da API e do relatório
├── web         controllers REST + TratadorDeErros (ProblemDetail, mensagens em português)
└── exception   NegocioException, EstoqueInsuficienteException, RecursoNaoEncontradoException
```

Principais endpoints: `/api/produtos`, `/api/producoes` (+ `/{id}/estorno`), `/api/movimentacoes`,
`/api/relatorios/periodo`, `/api/relatorios/excel`, `/api/backup/*`.

## Testes

```bat
mvnw.cmd test
```

Testes de integração com H2 em modo MySQL: produção, receita, estorno, saldo negativo/bloqueado, movimentações,
relatório + Excel, backup/restauração e API REST.
