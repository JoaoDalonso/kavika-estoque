/* =====================================================================
   Kavika Estoque - motor local para GitHub Pages / navegador offline.
   Mantém 100% de compatibilidade com a API e formato de backup do
   back-end Spring Boot, persistindo em IndexedDB + pasta/arquivo no HD.
   ===================================================================== */
(function (root) {
    'use strict';

    const DB_NOME = 'kavika_estoque_web';
    const DB_VERSAO = 1;
    const VERSAO_SNAPSHOT = 1;
    const LIMITE_DIAS_RELATORIO = 400;
    const TOLERANCIA_FUTURO_MS = 5 * 60 * 1000;

    const TIPO_PRODUTO = {
        INSUMO: 'Insumo',
        ITEM_CRIADO: 'Item criado',
    };

    const TIPO_MOV = {
        ENTRADA: {sentido: 1, descricao: 'Entrada', manual: true},
        SAIDA: {sentido: -1, descricao: 'Saída', manual: true},
        PRODUCAO: {sentido: 1, descricao: 'Produção (item criado)', manual: false},
        CONSUMO_PRODUCAO: {sentido: -1, descricao: 'Consumo em produção', manual: false},
        ESTORNO_PRODUCAO: {sentido: -1, descricao: 'Estorno de produção', manual: false},
        ESTORNO_CONSUMO: {sentido: 1, descricao: 'Estorno de consumo', manual: false},
        AJUSTE: {sentido: 0, descricao: 'Ajuste de inventário', manual: true},
    };

    const STATUS_LANC = {
        ATIVO: 'Ativo',
        ESTORNADO: 'Estornado',
    };

    const DIAS_SEMANA = [
        'Domingo', 'Segunda-feira', 'Terça-feira', 'Quarta-feira',
        'Quinta-feira', 'Sexta-feira', 'Sábado',
    ];

    class ErroApi extends Error {
        constructor(status, message) {
            super(message);
            this.status = status;
        }
    }

    // ------------------------------------------------------------ utilitários
    const pad = n => String(n).padStart(2, '0');
    const agoraLocal = () => new Date();

    function isoLocal(d = new Date()) {
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
    }

    function dataISO(d = new Date()) {
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
    }

    function fmtDataBR(iso) {
        const [y, m, d] = iso.slice(0, 10).split('-');
        return `${d}/${m}/${y}`;
    }

    function fmtHoraBR(iso) {
        return iso.slice(11, 16);
    }

    function fmtDataHoraBR(iso) {
        return `${fmtDataBR(iso)} ${fmtHoraBR(iso)}`;
    }

    function dataUtcExcel(yyyyMmDd) {
        const [y, m, d] = yyyyMmDd.slice(0, 10).split('-').map(Number);
        return new Date(Date.UTC(y, m - 1, d));
    }

    function limpar(texto) {
        if (texto === null || texto === undefined) return null;
        const s = String(texto).trim();
        return s.length ? s : null;
    }

    function exigirTexto(valor, campo, max) {
        const s = limpar(valor);
        if (!s) throw new ErroApi(400, `${campo} é obrigatório.`);
        if (max && s.length > max) throw new ErroApi(400, `${campo} deve ter no máximo ${max} caracteres.`);
        return s;
    }

    function exigirInteiro(valor, campo, min, max = 1_000_000) {
        const n = Number(valor);
        if (!Number.isInteger(n) || n < min || n > max) {
            throw new ErroApi(400, `${campo} inválido.`);
        }
        return n;
    }

    function validarIntervalo(inicioStr, fimStr) {
        const hoje = dataISO();
        const ini = inicioStr || hoje;
        const fim = fimStr || ini;
        if (!/^\d{4}-\d{2}-\d{2}$/.test(ini) || !/^\d{4}-\d{2}-\d{2}$/.test(fim)) {
            throw new ErroApi(400, 'Data inválida.');
        }
        const d1 = dataUtcExcel(ini);
        const d2 = dataUtcExcel(fim);
        if (d1 > d2) throw new ErroApi(422, 'A data inicial não pode ser posterior à data final.');
        const dias = Math.round((d2 - d1) / 86_400_000);
        if (dias > LIMITE_DIAS_RELATORIO) {
            throw new ErroApi(422, `O período máximo do relatório é de ${LIMITE_DIAS_RELATORIO} dias.`);
        }
        return {ini, fim};
    }

    function noPeriodo(iso, ini, fim) {
        const d = iso.slice(0, 10);
        return d >= ini && d <= fim;
    }

    function situacaoProduto(p) {
        if (p.saldoAtual < 0) return 'NEGATIVO';
        if (p.estoqueMinimo > 0 && p.saldoAtual <= p.estoqueMinimo) return 'BAIXO';
        return 'OK';
    }

    function respostaBlob(conteudo, tipo, filename) {
        const blob = conteudo instanceof Blob ? conteudo : new Blob([conteudo], {type: tipo});
        const headers = new Headers({
            'content-type': tipo,
            'content-disposition': `attachment; filename="${filename}"`,
        });
        return {
            ok: true,
            status: 200,
            headers,
            blob: async () => blob,
            json: async () => JSON.parse(await blob.text()),
        };
    }

    // ------------------------------------------------------------ IndexedDB + HD
    class ArmazenamentoIndexedDB {
        constructor(idbFactory) {
            this.idb = idbFactory || (typeof indexedDB !== 'undefined' ? indexedDB : null);
            this.dbPromise = null;
        }

        abrir() {
            if (this.dbPromise) return this.dbPromise;
            if (!this.idb) return Promise.reject(new ErroApi(500, 'IndexedDB indisponível neste navegador.'));
            this.dbPromise = new Promise((resolve, reject) => {
                const req = this.idb.open(DB_NOME, DB_VERSAO);
                req.onupgradeneeded = () => {
                    const db = req.result;
                    if (!db.objectStoreNames.contains('produtos')) {
                        const s = db.createObjectStore('produtos', {keyPath: 'id', autoIncrement: true});
                        s.createIndex('codigo', 'codigo', {unique: false});
                    }
                    if (!db.objectStoreNames.contains('lancamentos')) {
                        const s = db.createObjectStore('lancamentos', {keyPath: 'id', autoIncrement: true});
                        s.createIndex('dataHora', 'dataHora', {unique: false});
                    }
                    if (!db.objectStoreNames.contains('movimentacoes')) {
                        const s = db.createObjectStore('movimentacoes', {keyPath: 'id', autoIncrement: true});
                        s.createIndex('dataHora', 'dataHora', {unique: false});
                    }
                    if (!db.objectStoreNames.contains('meta')) {
                        db.createObjectStore('meta', {keyPath: 'chave'});
                    }
                };
                req.onsuccess = () => resolve(req.result);
                req.onerror = () => reject(req.error || new Error('Falha ao abrir banco local.'));
            });
            return this.dbPromise;
        }

        async carregarEstado() {
            const db = await this.abrir();
            return new Promise((resolve, reject) => {
                const tx = db.transaction(['produtos', 'lancamentos', 'movimentacoes', 'meta'], 'readonly');
                const res = {};
                ['produtos', 'lancamentos', 'movimentacoes', 'meta'].forEach(nome => {
                    const r = tx.objectStore(nome).getAll();
                    r.onsuccess = () => { res[nome] = r.result; };
                });
                tx.oncomplete = () => {
                    const meta = new Map(res.meta.map(m => [m.chave, m.valor]));
                    resolve({
                        produtos: res.produtos,
                        lancamentos: res.lancamentos,
                        movimentacoes: res.movimentacoes,
                        meta,
                    });
                };
                tx.onerror = () => reject(tx.error);
            });
        }

        async salvarTudo(produtos, lancamentos, movimentacoes) {
            const db = await this.abrir();
            return new Promise((resolve, reject) => {
                const tx = db.transaction(['produtos', 'lancamentos', 'movimentacoes'], 'readwrite');
                const pStore = tx.objectStore('produtos');
                const lStore = tx.objectStore('lancamentos');
                const mStore = tx.objectStore('movimentacoes');
                pStore.clear();
                lStore.clear();
                mStore.clear();
                produtos.forEach(p => pStore.put(p));
                lancamentos.forEach(l => lStore.put(l));
                movimentacoes.forEach(m => mStore.put(m));
                tx.oncomplete = () => resolve();
                tx.onerror = () => reject(tx.error);
            });
        }

        async salvarMeta(chave, valor) {
            const db = await this.abrir();
            return new Promise((resolve, reject) => {
                const tx = db.transaction(['meta'], 'readwrite');
                if (valor === null || valor === undefined) {
                    tx.objectStore('meta').delete(chave);
                } else {
                    tx.objectStore('meta').put({chave, valor});
                }
                tx.oncomplete = () => resolve();
                tx.onerror = () => reject(tx.error);
            });
        }
    }

    // ------------------------------------------------------------ ExcelJS (6 abas idênticas ao back-end)
    async function gerarPlanilhaExcel(rel, ExcelLib) {
        const Excel = ExcelLib || root.ExcelJS;
        if (!Excel) {
            throw new ErroApi(500, 'Biblioteca ExcelJS não carregada.');
        }
        const wb = new Excel.Workbook();
        wb.creator = 'Kavika Estoque';
        wb.created = new Date();

        const BORDA = {
            top: {style: 'thin', color: {argb: 'FFCBD5E1'}},
            left: {style: 'thin', color: {argb: 'FFCBD5E1'}},
            bottom: {style: 'thin', color: {argb: 'FFCBD5E1'}},
            right: {style: 'thin', color: {argb: 'FFCBD5E1'}},
        };
        const estilo = {
            titulo: {font: {bold: true, size: 16, color: {argb: 'FF1E3A8A'}}, alignment: {vertical: 'middle'}},
            secao: {
                font: {bold: true, color: {argb: 'FFFFFFFF'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FF334155'}},
                alignment: {vertical: 'middle'},
            },
            cab: {
                font: {bold: true, color: {argb: 'FFFFFFFF'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FF1E3A8A'}},
                alignment: {horizontal: 'center', vertical: 'middle'},
                border: BORDA,
            },
            cel: {border: BORDA, alignment: {vertical: 'middle'}},
            centro: {border: BORDA, alignment: {horizontal: 'center', vertical: 'middle'}},
            int: {border: BORDA, alignment: {horizontal: 'right', vertical: 'middle'}, numFmt: '#,##0'},
            intNeg: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FF991B1B'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFFEE2E2'}},
                alignment: {horizontal: 'right', vertical: 'middle'},
                numFmt: '#,##0',
            },
            intKpi: {
                border: BORDA,
                font: {bold: true},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFDBEAFE'}},
                alignment: {horizontal: 'right', vertical: 'middle'},
                numFmt: '#,##0',
            },
            dec: {border: BORDA, alignment: {horizontal: 'right', vertical: 'middle'}, numFmt: '#,##0.00'},
            data: {border: BORDA, alignment: {horizontal: 'center', vertical: 'middle'}, numFmt: 'dd/mm/yyyy'},
            tot: {
                border: BORDA,
                font: {bold: true},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFE2E8F0'}},
                alignment: {vertical: 'middle'},
            },
            totInt: {
                border: BORDA,
                font: {bold: true},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFE2E8F0'}},
                alignment: {horizontal: 'right', vertical: 'middle'},
                numFmt: '#,##0',
            },
            ok: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FF15803D'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFDCFCE7'}},
                alignment: {horizontal: 'center', vertical: 'middle'},
            },
            aviso: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FFA16207'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFFEF9C3'}},
                alignment: {horizontal: 'center', vertical: 'middle'},
            },
            alerta: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FF991B1B'}},
                fill: {type: 'pattern', pattern: 'solid', fgColor: {argb: 'FFFEE2E2'}},
                alignment: {horizontal: 'center', vertical: 'middle'},
            },
            varPos: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FF15803D'}},
                alignment: {horizontal: 'right', vertical: 'middle'},
                numFmt: '+#,##0;-#,##0;0',
            },
            varNeg: {
                border: BORDA,
                font: {bold: true, color: {argb: 'FF991B1B'}},
                alignment: {horizontal: 'right', vertical: 'middle'},
                numFmt: '+#,##0;-#,##0;0',
            },
        };

        const aplicarEstilo = (row, colIdx, val, st) => {
            const c = row.getCell(colIdx);
            if (val !== undefined) c.value = val;
            Object.assign(c, st);
            return c;
        };

        const addCab = (sheet, rowNum, titulos) => {
            const row = sheet.getRow(rowNum);
            row.height = 22;
            titulos.forEach((t, i) => aplicarEstilo(row, i + 1, t, estilo.cab));
        };

        const addSecao = (sheet, rowNum, texto, cols) => {
            const row = sheet.getRow(rowNum);
            for (let c = 1; c <= cols; c++) aplicarEstilo(row, c, c === 1 ? texto : null, estilo.secao);
            sheet.mergeCells(rowNum, 1, rowNum, cols);
            return rowNum + 1;
        };

        const letraCol = n => {
            let s = '';
            while (n > 0) {
                const m = (n - 1) % 26;
                s = String.fromCharCode(65 + m) + s;
                n = Math.floor((n - 1) / 26);
            }
            return s;
        };

        const addTotais = (sheet, rowNum, ini, colDe, colAte, rotulo) => {
            const row = sheet.getRow(rowNum);
            for (let c = 1; c <= colAte; c++) aplicarEstilo(row, c, c === 1 ? rotulo : null, estilo.tot);
            for (let c = colDe; c <= colAte; c++) {
                const col = letraCol(c);
                const val = rowNum > ini ? {formula: `SUM(${col}${ini}:${col}${rowNum - 1})`} : 0;
                aplicarEstilo(row, c, val, estilo.totInt);
            }
        };

        const largura = (sheet, widths) => {
            widths.forEach((w, i) => { sheet.getColumn(i + 1).width = w; });
        };

        const acabamento = (sheet, cabRow, ultimaRow, cols) => {
            sheet.views = [{state: 'frozen', ySplit: cabRow}];
            if (ultimaRow > cabRow) {
                sheet.autoFilter = {from: {row: cabRow, column: 1}, to: {row: ultimaRow, column: cols}};
            }
        };

        // 1. Resumo
        {
            const s = wb.addWorksheet('Resumo');
            largura(s, [14, 38, 18, 18, 18, 14]);
            let r = 1;
            const tit = s.getRow(r);
            tit.height = 28;
            aplicarEstilo(tit, 1, 'KAVIKA - Relatório de Estoque e Produção', estilo.titulo);
            s.mergeCells(1, 1, 1, 6);
            r++;
            aplicarEstilo(s.getRow(r), 1, 'Período:', {font: {bold: true}});
            aplicarEstilo(s.getRow(r), 2, `${fmtDataBR(rel.inicio)} a ${fmtDataBR(rel.fim)}`, {});
            r++;
            aplicarEstilo(s.getRow(r), 1, 'Gerado em:', {font: {bold: true}});
            aplicarEstilo(s.getRow(r), 2, fmtDataHoraBR(rel.geradoEm), {});
            r += 2;

            r = addSecao(s, r, 'INDICADORES DO PERÍODO', 6);
            const t = rel.totais;
            const kpis = [
                ['Lançamentos de produção (ativos)', t.lancamentosAtivos],
                ['Itens criados (total produzido)', t.itensProduzidos],
                ['Insumos consumidos (total de peças)', t.insumosConsumidos],
                ['Lançamentos estornados', t.estornados],
                ['Entradas de estoque (peças recebidas)', t.entradas],
                ['Saídas avulsas (peças retiradas)', t.saidasAvulsas],
                ['Produtos em alerta (negativo/baixo) hoje', t.produtosEmAlerta],
            ];
            kpis.forEach(([nome, val]) => {
                const row = s.getRow(r);
                aplicarEstilo(row, 1, nome, estilo.cel);
                aplicarEstilo(row, 2, null, estilo.cel);
                s.mergeCells(r, 1, r, 2);
                aplicarEstilo(row, 3, val, estilo.intKpi);
                r++;
            });
            r++;

            r = addSecao(s, r, 'PRODUÇÃO POR ITEM CRIADO', 6);
            addCab(s, r++, ['Código', 'Item criado', 'Qtd produzida', 'Nº lançamentos']);
            let ini = r;
            rel.producaoPorItem.forEach(p => {
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, p.codigo, estilo.cel);
                aplicarEstilo(row, 2, p.nome, estilo.cel);
                aplicarEstilo(row, 3, p.quantidade, estilo.int);
                aplicarEstilo(row, 4, p.lancamentos, estilo.int);
            });
            addTotais(s, r++, ini, 3, 4, 'TOTAL');
            r++;

            r = addSecao(s, r, 'CONSUMO POR INSUMO', 6);
            addCab(s, r++, ['Código', 'Insumo', 'Unidade', 'Qtd consumida', 'Saldo atual']);
            ini = r;
            rel.consumoPorInsumo.forEach(c => {
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, c.codigo, estilo.cel);
                aplicarEstilo(row, 2, c.nome, estilo.cel);
                aplicarEstilo(row, 3, c.unidade, estilo.cel);
                aplicarEstilo(row, 4, c.quantidade, estilo.int);
                aplicarEstilo(row, 5, c.saldoAtual, c.saldoAtual < 0 ? estilo.intNeg : estilo.int);
            });
            addTotais(s, r++, ini, 4, 4, 'TOTAL');
            r++;

            r = addSecao(s, r, 'FECHAMENTO POR DIA', 6);
            addCab(s, r++, ['Data', 'Dia da semana', 'Lançamentos', 'Itens produzidos', 'Insumos consumidos']);
            ini = r;
            rel.porDia.forEach(d => {
                const dt = dataUtcExcel(d.data);
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, dt, estilo.data);
                aplicarEstilo(row, 2, DIAS_SEMANA[dt.getUTCDay()], estilo.cel);
                aplicarEstilo(row, 3, d.lancamentos, estilo.int);
                aplicarEstilo(row, 4, d.itensProduzidos, estilo.int);
                aplicarEstilo(row, 5, d.insumosConsumidos, estilo.int);
            });
            addTotais(s, r, ini, 3, 5, 'TOTAL');
        }

        // 2. Cálculo por Item
        {
            const s = wb.addWorksheet('Cálculo por Item');
            largura(s, [14, 34, 16, 14, 34, 16, 22]);
            addCab(s, 1, ['Cód. item', 'Item criado', 'Qtd produzida', 'Cód. insumo', 'Insumo', 'Qtd consumida', 'Consumo por unidade']);
            let r = 2;
            rel.calculoPorItem.forEach(c => {
                const row = s.getRow(r);
                aplicarEstilo(row, 1, c.itemCodigo, estilo.cel);
                aplicarEstilo(row, 2, c.itemNome, estilo.cel);
                aplicarEstilo(row, 3, c.itemProduzido, estilo.int);
                aplicarEstilo(row, 4, c.insumoCodigo, estilo.cel);
                aplicarEstilo(row, 5, c.insumoNome, estilo.cel);
                aplicarEstilo(row, 6, c.insumoConsumido, estilo.int);
                aplicarEstilo(row, 7, {formula: `IFERROR(F${r}/C${r},0)`}, estilo.dec);
                r++;
            });
            acabamento(s, 1, r - 1, 7);
        }

        // 3. Lançamentos
        {
            const s = wb.addWorksheet('Lançamentos');
            largura(s, [10, 13, 9, 32, 16, 18, 13, 14, 50, 14, 40]);
            addCab(s, 1, ['Nº', 'Data', 'Hora', 'Item criado', 'Qtd produzida', 'Operador', 'Status',
                'Soma ao estoque', 'Insumos usados', 'Total insumos', 'Observação / motivo do estorno']);
            const lista = [...rel.lancamentos].reverse();
            let r = 2;
            lista.forEach(l => {
                const estornado = l.status === 'ESTORNADO';
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, l.id, estilo.int);
                aplicarEstilo(row, 2, dataUtcExcel(l.dataHora), estilo.data);
                aplicarEstilo(row, 3, fmtHoraBR(l.dataHora), estilo.centro);
                aplicarEstilo(row, 4, l.itemCriadoNome, estilo.cel);
                aplicarEstilo(row, 5, l.quantidade, estilo.int);
                aplicarEstilo(row, 6, l.operador || '', estilo.cel);
                aplicarEstilo(row, 7, STATUS_LANC[l.status], estornado ? estilo.alerta : estilo.ok);
                aplicarEstilo(row, 8, l.adicionouAoEstoque ? 'Sim' : 'Não', estilo.centro);
                aplicarEstilo(row, 9, l.itens.map(c => `${c.insumoNome} x${c.quantidade}`).join('; '), estilo.cel);
                aplicarEstilo(row, 10, l.totalInsumos, estilo.int);
                const obs = estornado
                    ? `ESTORNADO em ${fmtDataHoraBR(l.estornadoEm)}: ${l.motivoEstorno}${l.observacao ? ` | ${l.observacao}` : ''}`
                    : (l.observacao || '');
                aplicarEstilo(row, 11, obs, estilo.cel);
            });
            if (lista.length) {
                const fim = r - 1;
                const tot = s.getRow(r);
                for (let c = 1; c <= 11; c++) aplicarEstilo(tot, c, c === 1 ? 'TOTAL (somente ativos)' : null, estilo.tot);
                s.mergeCells(r, 1, r, 4);
                aplicarEstilo(tot, 5, {formula: `SUMIF(G2:G${fim},"Ativo",E2:E${fim})`}, estilo.totInt);
                aplicarEstilo(tot, 10, {formula: `SUMIF(G2:G${fim},"Ativo",J2:J${fim})`}, estilo.totInt);
            }
            acabamento(s, 1, lista.length + 1, 11);
        }

        // 4. Detalhe de Insumos
        {
            const s = wb.addWorksheet('Detalhe de Insumos');
            largura(s, [10, 13, 9, 32, 16, 14, 34, 14, 13]);
            addCab(s, 1, ['Lanç. Nº', 'Data', 'Hora', 'Item criado', 'Qtd produzida', 'Cód. insumo', 'Insumo', 'Qtd usada', 'Status']);
            let r = 2;
            [...rel.lancamentos].reverse().forEach(l => {
                const estornado = l.status === 'ESTORNADO';
                l.itens.forEach(c => {
                    const row = s.getRow(r++);
                    aplicarEstilo(row, 1, l.id, estilo.int);
                    aplicarEstilo(row, 2, dataUtcExcel(l.dataHora), estilo.data);
                    aplicarEstilo(row, 3, fmtHoraBR(l.dataHora), estilo.centro);
                    aplicarEstilo(row, 4, l.itemCriadoNome, estilo.cel);
                    aplicarEstilo(row, 5, l.quantidade, estilo.int);
                    aplicarEstilo(row, 6, c.insumoCodigo, estilo.cel);
                    aplicarEstilo(row, 7, c.insumoNome, estilo.cel);
                    aplicarEstilo(row, 8, c.quantidade, estilo.int);
                    aplicarEstilo(row, 9, STATUS_LANC[l.status], estornado ? estilo.alerta : estilo.ok);
                });
            });
            acabamento(s, 1, r - 1, 9);
        }

        // 5. Estoque Atual
        {
            const s = wb.addWorksheet('Estoque Atual');
            largura(s, [14, 40, 14, 10, 12, 14, 14, 10]);
            addCab(s, 1, ['Código', 'Produto', 'Tipo', 'Unidade', 'Saldo atual', 'Estoque mínimo', 'Situação', 'Ativo']);
            let r = 2;
            rel.estoque.forEach(p => {
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, p.codigo, estilo.cel);
                aplicarEstilo(row, 2, p.nome, estilo.cel);
                aplicarEstilo(row, 3, p.tipoDescricao, estilo.cel);
                aplicarEstilo(row, 4, p.unidade, estilo.centro);
                aplicarEstilo(row, 5, p.saldoAtual, p.situacao === 'NEGATIVO' ? estilo.intNeg : estilo.int);
                aplicarEstilo(row, 6, p.estoqueMinimo, estilo.int);
                const st = p.situacao === 'NEGATIVO' ? estilo.alerta : (p.situacao === 'BAIXO' ? estilo.aviso : estilo.ok);
                const txt = p.situacao === 'NEGATIVO' ? 'Saldo negativo' : (p.situacao === 'BAIXO' ? 'Estoque baixo' : 'OK');
                aplicarEstilo(row, 7, txt, st);
                aplicarEstilo(row, 8, p.ativo ? 'Sim' : 'Não', estilo.centro);
            });
            acabamento(s, 1, r - 1, 8);
        }

        // 6. Movimentações
        {
            const s = wb.addWorksheet('Movimentações');
            largura(s, [13, 9, 14, 36, 26, 12, 12, 12, 60]);
            addCab(s, 1, ['Data', 'Hora', 'Código', 'Produto', 'Tipo', 'Variação', 'Saldo após', 'Lanç. Nº', 'Observação']);
            let r = 2;
            [...rel.movimentacoes].reverse().forEach(m => {
                const row = s.getRow(r++);
                aplicarEstilo(row, 1, dataUtcExcel(m.dataHora), estilo.data);
                aplicarEstilo(row, 2, fmtHoraBR(m.dataHora), estilo.centro);
                aplicarEstilo(row, 3, m.produtoCodigo, estilo.cel);
                aplicarEstilo(row, 4, m.produtoNome, estilo.cel);
                aplicarEstilo(row, 5, m.tipoDescricao, estilo.cel);
                aplicarEstilo(row, 6, m.delta, m.delta < 0 ? estilo.varNeg : estilo.varPos);
                aplicarEstilo(row, 7, m.saldoApos, m.saldoApos < 0 ? estilo.intNeg : estilo.int);
                aplicarEstilo(row, 8, m.lancamentoId || null, estilo.int);
                aplicarEstilo(row, 9, m.observacao || '', estilo.cel);
            });
            acabamento(s, 1, r - 1, 9);
        }

        return wb.xlsx.writeBuffer();
    }

    // ------------------------------------------------------------ motor principal
    class MotorLocalKavika {
        constructor(opcoes = {}) {
            this.storage = opcoes.storage || new ArmazenamentoIndexedDB(opcoes.indexedDB);
            this.excelLib = opcoes.excelLib || null;
            this.produtos = [];
            this.lancamentos = [];
            this.movimentacoes = [];
            this.seq = {produto: 1, lancamento: 1, movimentacao: 1};
            this.config = {permitirSaldoNegativo: true};
            this.hdHandle = null;
            this.ultimoBackup = null;
            this.ultimoErro = null;
            this.pronto = null;
            this.timerBackup = null;
        }

        async iniciar() {
            if (this.pronto) return this.pronto;
            this.pronto = (async () => {
                try {
                    if (typeof navigator !== 'undefined' && navigator.storage && navigator.storage.persist) {
                        navigator.storage.persist().catch(() => {});
                    }
                    const estado = await this.storage.carregarEstado();
                    this.produtos = estado.produtos || [];
                    this.lancamentos = estado.lancamentos || [];
                    this.movimentacoes = estado.movimentacoes || [];
                    this.seq.produto = Math.max(0, ...this.produtos.map(p => p.id || 0)) + 1;
                    this.seq.lancamento = Math.max(0, ...this.lancamentos.map(l => l.id || 0)) + 1;
                    this.seq.movimentacao = Math.max(0, ...this.movimentacoes.map(m => m.id || 0)) + 1;
                    const cfg = estado.meta.get('config');
                    if (cfg && typeof cfg.permitirSaldoNegativo === 'boolean') {
                        this.config.permitirSaldoNegativo = cfg.permitirSaldoNegativo;
                    }
                    this.hdHandle = estado.meta.get('hdHandle') || null;
                    this.ultimoBackup = estado.meta.get('ultimoBackup') || null;
                    this.ultimoErro = estado.meta.get('ultimoErro') || null;
                } catch (e) {
                    this.ultimoErro = e.message;
                }
            })();
            return this.pronto;
        }

        async persistir(agendarHd = true) {
            await this.storage.salvarTudo(this.produtos, this.lancamentos, this.movimentacoes);
            if (agendarHd && this.hdHandle) {
                clearTimeout(this.timerBackup);
                this.timerBackup = setTimeout(() => {
                    this.executarBackupHd(false).catch(() => {});
                }, 1200);
            }
        }

        // -------------------------------------------------------- mapeamentos
        produtoPorId(id) {
            const num = Number(id);
            return this.produtos.find(p => p.id === num) || null;
        }

        produtoPorCodigo(codigo) {
            const cod = codigo.toLowerCase();
            return this.produtos.find(p => p.codigo.toLowerCase() === cod) || null;
        }

        produtoDTO(p) {
            return {
                id: p.id,
                codigo: p.codigo,
                nome: p.nome,
                tipo: p.tipo,
                tipoDescricao: TIPO_PRODUTO[p.tipo],
                unidade: p.unidade,
                saldoAtual: p.saldoAtual,
                estoqueMinimo: p.estoqueMinimo,
                ativo: p.ativo,
                situacao: situacaoProduto(p),
                receita: p.tipo === 'ITEM_CRIADO'
                    ? (p.receita || []).map(r => {
                        const ins = this.produtoPorId(r.insumoId);
                        return {
                            insumoId: r.insumoId,
                            insumoCodigo: ins ? ins.codigo : '',
                            insumoNome: ins ? ins.nome : '',
                            unidade: ins ? ins.unidade : 'un',
                            quantidadePorUnidade: r.quantidadePorUnidade,
                        };
                    })
                    : [],
            };
        }

        lancamentoDTO(l) {
            const item = this.produtoPorId(l.itemCriadoId);
            const itens = (l.itens || []).map(c => {
                const ins = this.produtoPorId(c.insumoId);
                return {
                    insumoId: c.insumoId,
                    insumoCodigo: ins ? ins.codigo : '',
                    insumoNome: ins ? ins.nome : '',
                    unidade: ins ? ins.unidade : 'un',
                    quantidade: c.quantidade,
                };
            });
            return {
                id: l.id,
                dataHora: l.dataHora,
                itemCriadoId: l.itemCriadoId,
                itemCriadoCodigo: item ? item.codigo : '',
                itemCriadoNome: item ? item.nome : '',
                quantidade: l.quantidade,
                operador: l.operador || null,
                observacao: l.observacao || null,
                adicionouAoEstoque: l.adicionouAoEstoque,
                status: l.status,
                estornadoEm: l.estornadoEm || null,
                motivoEstorno: l.motivoEstorno || null,
                totalInsumos: itens.reduce((s, c) => s + c.quantidade, 0),
                itens,
            };
        }

        movimentacaoDTO(m) {
            const p = this.produtoPorId(m.produtoId);
            return {
                id: m.id,
                dataHora: m.dataHora,
                produtoId: m.produtoId,
                produtoCodigo: p ? p.codigo : '',
                produtoNome: p ? p.nome : '',
                tipo: m.tipo,
                tipoDescricao: TIPO_MOV[m.tipo].descricao,
                delta: m.delta,
                saldoApos: m.saldoApos,
                observacao: m.observacao || null,
                lancamentoId: m.lancamentoId || null,
            };
        }

        // -------------------------------------------------------- produtos
        listarProdutos(params) {
            const tipo = params.get('tipo') || null;
            const busca = (params.get('busca') || '').trim().toLowerCase();
            const incluirInativos = params.get('incluirInativos') === 'true';
            return [...this.produtos]
                .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'))
                .filter(p => incluirInativos || p.ativo)
                .filter(p => !tipo || p.tipo === tipo)
                .filter(p => !busca || p.nome.toLowerCase().includes(busca) || p.codigo.toLowerCase().includes(busca))
                .map(p => this.produtoDTO(p));
        }

        obterProduto(id) {
            const p = this.produtoPorId(id);
            if (!p) throw new ErroApi(404, `Produto não encontrado(a): ${id}`);
            return this.produtoDTO(p);
        }

        resolverReceita(tipo, receitaReq) {
            if (!receitaReq || !receitaReq.length) return [];
            if (tipo !== 'ITEM_CRIADO') throw new ErroApi(422, 'Apenas itens criados podem ter receita.');
            const mapa = new Map();
            for (const linha of receitaReq) {
                const insumoId = exigirInteiro(linha.insumoId, 'Insumo da receita', 1, Number.MAX_SAFE_INTEGER);
                const qtd = exigirInteiro(linha.quantidadePorUnidade, 'Quantidade por unidade', 1);
                mapa.set(insumoId, (mapa.get(insumoId) || 0) + qtd);
            }
            const lista = [];
            mapa.forEach((quantidadePorUnidade, insumoId) => {
                const ins = this.produtoPorId(insumoId);
                if (!ins) throw new ErroApi(404, `Produto não encontrado(a): ${insumoId}`);
                if (ins.tipo !== 'INSUMO') {
                    throw new ErroApi(422, `'${ins.nome}' não é um insumo e não pode compor a receita.`);
                }
                lista.push({insumoId, quantidadePorUnidade});
            });
            return lista;
        }

        async criarProduto(req) {
            const codigo = exigirTexto(req.codigo, 'Código', 40);
            const nome = exigirTexto(req.nome, 'Nome', 150);
            if (!TIPO_PRODUTO[req.tipo]) throw new ErroApi(400, 'Tipo de produto inválido.');
            if (this.produtoPorCodigo(codigo)) {
                throw new ErroApi(422, `Já existe um produto com o código '${codigo}'.`);
            }
            const unidade = limpar(req.unidade) || 'un';
            const estoqueMinimo = req.estoqueMinimo == null ? 0 : exigirInteiro(req.estoqueMinimo, 'Estoque mínimo', 0);
            const saldoInicial = req.saldoInicial == null ? 0 : exigirInteiro(req.saldoInicial, 'Saldo inicial', 0);
            const receita = this.resolverReceita(req.tipo, req.receita);

            const novo = {
                id: this.seq.produto++,
                codigo,
                nome,
                tipo: req.tipo,
                unidade: unidade.slice(0, 20),
                saldoAtual: 0,
                estoqueMinimo,
                ativo: true,
                criadoEm: isoLocal(),
                receita,
            };
            this.produtos.push(novo);
            if (saldoInicial > 0) {
                this.aplicarMovimento(novo, 'ENTRADA', saldoInicial, 'Saldo inicial', null, isoLocal(), true);
            }
            await this.persistir();
            return this.produtoDTO(novo);
        }

        async atualizarProduto(id, req) {
            const p = this.produtoPorId(id);
            if (!p) throw new ErroApi(404, `Produto não encontrado(a): ${id}`);
            if (p.tipo !== req.tipo) {
                throw new ErroApi(422, 'O tipo do produto não pode ser alterado depois de criado.');
            }
            const codigo = exigirTexto(req.codigo, 'Código', 40);
            const nome = exigirTexto(req.nome, 'Nome', 150);
            const outro = this.produtoPorCodigo(codigo);
            if (outro && outro.id !== p.id) {
                throw new ErroApi(422, `Já existe um produto com o código '${codigo}'.`);
            }
            const unidade = limpar(req.unidade) || 'un';
            const estoqueMinimo = req.estoqueMinimo == null ? 0 : exigirInteiro(req.estoqueMinimo, 'Estoque mínimo', 0);
            const receita = (p.tipo === 'ITEM_CRIADO' && req.receita != null)
                ? this.resolverReceita(p.tipo, req.receita)
                : p.receita;

            p.codigo = codigo;
            p.nome = nome;
            p.unidade = unidade.slice(0, 20);
            p.estoqueMinimo = estoqueMinimo;
            p.receita = receita;

            await this.persistir();
            return this.produtoDTO(p);
        }

        async alterarAtivo(id, valor) {
            const p = this.produtoPorId(id);
            if (!p) throw new ErroApi(404, `Produto não encontrado(a): ${id}`);
            p.ativo = Boolean(valor);
            await this.persistir();
            return this.produtoDTO(p);
        }

        // -------------------------------------------------------- movimentações e produção
        aplicarMovimento(produto, tipo, quantidade, observacao, lancamentoId, quando, forcar) {
            const meta = TIPO_MOV[tipo];
            if (!meta || meta.sentido === 0) throw new ErroApi(422, 'Tipo de movimentação inválido.');
            if (quantidade <= 0) throw new ErroApi(422, 'A quantidade deve ser maior que zero.');
            if (meta.sentido < 0 && !forcar && !this.config.permitirSaldoNegativo && produto.saldoAtual < quantidade) {
                throw new ErroApi(422, `Estoque insuficiente de '${produto.nome}': saldo ${produto.saldoAtual}, necessário ${quantidade}.`);
            }
            produto.saldoAtual += meta.sentido * quantidade;
            const mov = {
                id: this.seq.movimentacao++,
                dataHora: quando,
                produtoId: produto.id,
                tipo,
                delta: meta.sentido * quantidade,
                saldoApos: produto.saldoAtual,
                observacao: limpar(observacao),
                lancamentoId: lancamentoId || null,
            };
            this.movimentacoes.push(mov);
            return mov;
        }

        async registrarMovManual(req) {
            const meta = TIPO_MOV[req.tipo];
            if (!meta || !meta.manual) {
                throw new ErroApi(422, `Tipo de movimentação não permitido manualmente: ${req.tipo}`);
            }
            const p = this.produtoPorId(req.produtoId);
            if (!p) throw new ErroApi(404, `Produto não encontrado(a): ${req.produtoId}`);
            if (!p.ativo) throw new ErroApi(422, `O produto '${p.nome}' está inativo.`);
            const quando = isoLocal();
            let mov;
            if (req.tipo === 'AJUSTE') {
                const novoSaldo = exigirInteiro(req.quantidade, 'Saldo contado', 0);
                const delta = novoSaldo - p.saldoAtual;
                p.saldoAtual = novoSaldo;
                mov = {
                    id: this.seq.movimentacao++,
                    dataHora: quando,
                    produtoId: p.id,
                    tipo: 'AJUSTE',
                    delta,
                    saldoApos: p.saldoAtual,
                    observacao: limpar(req.observacao) || 'Contagem de inventário',
                    lancamentoId: null,
                };
                this.movimentacoes.push(mov);
            } else {
                const qtd = exigirInteiro(req.quantidade, 'Quantidade', 1);
                mov = this.aplicarMovimento(p, req.tipo, qtd, req.observacao, null, quando, false);
            }
            await this.persistir();
            return this.movimentacaoDTO(mov);
        }

        listarMovimentacoes(params) {
            const {ini, fim} = validarIntervalo(params.get('inicio'), params.get('fim'));
            const produtoId = params.get('produtoId') ? Number(params.get('produtoId')) : null;
            return [...this.movimentacoes]
                .filter(m => noPeriodo(m.dataHora, ini, fim))
                .filter(m => !produtoId || m.produtoId === produtoId)
                .sort((a, b) => b.dataHora.localeCompare(a.dataHora) || b.id - a.id)
                .map(m => this.movimentacaoDTO(m));
        }

        async registrarProducao(req) {
            const item = this.produtoPorId(req.itemCriadoId);
            if (!item) throw new ErroApi(404, `Produto não encontrado(a): ${req.itemCriadoId}`);
            if (item.tipo !== 'ITEM_CRIADO') {
                throw new ErroApi(422, `'${item.nome}' é um insumo; escolha um item criado.`);
            }
            if (!item.ativo) throw new ErroApi(422, `O item '${item.nome}' está inativo.`);
            const qtdProduzida = exigirInteiro(req.quantidade, 'Quantidade produzida', 1);

            const agora = agoraLocal();
            let quando = isoLocal(agora);
            if (req.dataHora) {
                const dt = new Date(req.dataHora);
                if (Number.isNaN(dt.getTime())) throw new ErroApi(400, 'Data/hora inválida.');
                if (dt.getTime() > agora.getTime() + TOLERANCIA_FUTURO_MS) {
                    throw new ErroApi(422, 'A data/hora do lançamento não pode estar no futuro.');
                }
                quando = req.dataHora.length === 16 ? `${req.dataHora}:00` : req.dataHora.slice(0, 19);
            }

            const consumo = new Map();
            if (Array.isArray(req.itens) && req.itens.length) {
                for (const c of req.itens) {
                    const insId = exigirInteiro(c.insumoId, 'Insumo', 1, Number.MAX_SAFE_INTEGER);
                    const q = exigirInteiro(c.quantidade, 'Quantidade do insumo', 1);
                    consumo.set(insId, (consumo.get(insId) || 0) + q);
                }
            }
            if (!consumo.size && item.receita && item.receita.length) {
                for (const r of item.receita) {
                    consumo.set(r.insumoId, (consumo.get(r.insumoId) || 0) + r.quantidadePorUnidade * qtdProduzida);
                }
            }
            if (!consumo.size) {
                throw new ErroApi(422, `Informe ao menos um insumo usado (o item '${item.nome}' não tem receita cadastrada).`);
            }

            const insumosValidados = [];
            for (const [insId, q] of consumo.entries()) {
                const ins = this.produtoPorId(insId);
                if (!ins) throw new ErroApi(404, `Insumo não encontrado(a): ${insId}`);
                if (ins.tipo !== 'INSUMO') throw new ErroApi(422, `'${ins.nome}' não é um insumo.`);
                if (!ins.ativo) throw new ErroApi(422, `O insumo '${ins.nome}' está inativo.`);
                if (!this.config.permitirSaldoNegativo && ins.saldoAtual < q) {
                    throw new ErroApi(422, `Estoque insuficiente de '${ins.nome}': saldo ${ins.saldoAtual}, necessário ${q}.`);
                }
                insumosValidados.push({insumo: ins, quantidade: q});
            }

            const adicionar = req.adicionarAoEstoque === null || req.adicionarAoEstoque === undefined
                ? true : Boolean(req.adicionarAoEstoque);
            const lanc = {
                id: this.seq.lancamento++,
                dataHora: quando,
                itemCriadoId: item.id,
                quantidade: qtdProduzida,
                operador: limpar(req.operador),
                observacao: limpar(req.observacao),
                adicionouAoEstoque: adicionar,
                status: 'ATIVO',
                estornadoEm: null,
                motivoEstorno: null,
                itens: insumosValidados.map(x => ({insumoId: x.insumo.id, quantidade: x.quantidade})),
            };
            this.lancamentos.push(lanc);

            const ref = `Produção #${lanc.id} - ${item.nome} x${qtdProduzida}`;
            for (const {insumo, quantidade} of insumosValidados) {
                this.aplicarMovimento(insumo, 'CONSUMO_PRODUCAO', quantidade, ref, lanc.id, quando, false);
            }
            if (adicionar) {
                this.aplicarMovimento(item, 'PRODUCAO', qtdProduzida, ref, lanc.id, quando, true);
            }
            await this.persistir();
            return this.lancamentoDTO(lanc);
        }

        async estornarProducao(id, req) {
            const num = Number(id);
            const lanc = this.lancamentos.find(l => l.id === num);
            if (!lanc) throw new ErroApi(404, `Lançamento não encontrado(a): ${id}`);
            if (lanc.status === 'ESTORNADO') throw new ErroApi(422, 'Este lançamento já foi estornado.');
            const motivo = exigirTexto(req && req.motivo, 'Motivo do estorno', 300);

            const agora = isoLocal();
            lanc.status = 'ESTORNADO';
            lanc.estornadoEm = agora;
            lanc.motivoEstorno = motivo;

            const ref = `Estorno da produção #${lanc.id}: ${motivo}`;
            for (const c of lanc.itens) {
                const ins = this.produtoPorId(c.insumoId);
                this.aplicarMovimento(ins, 'ESTORNO_CONSUMO', c.quantidade, ref, lanc.id, agora, true);
            }
            if (lanc.adicionouAoEstoque) {
                const item = this.produtoPorId(lanc.itemCriadoId);
                this.aplicarMovimento(item, 'ESTORNO_PRODUCAO', lanc.quantidade, ref, lanc.id, agora, true);
            }
            await this.persistir();
            return this.lancamentoDTO(lanc);
        }

        listarProducoes(params) {
            const {ini, fim} = validarIntervalo(params.get('inicio'), params.get('fim'));
            return [...this.lancamentos]
                .filter(l => noPeriodo(l.dataHora, ini, fim))
                .sort((a, b) => b.dataHora.localeCompare(a.dataHora) || b.id - a.id)
                .map(l => this.lancamentoDTO(l));
        }

        // -------------------------------------------------------- relatórios
        gerarRelatorio(inicioStr, fimStr) {
            const {ini, fim} = validarIntervalo(inicioStr, fimStr);
            const todos = [...this.lancamentos]
                .filter(l => noPeriodo(l.dataHora, ini, fim))
                .sort((a, b) => b.dataHora.localeCompare(a.dataHora) || b.id - a.id);
            const ativos = todos.filter(l => l.status === 'ATIVO');
            const movs = [...this.movimentacoes]
                .filter(m => noPeriodo(m.dataHora, ini, fim))
                .sort((a, b) => b.dataHora.localeCompare(a.dataHora) || b.id - a.id);
            const estoque = [...this.produtos]
                .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'));

            const prodMapa = new Map();
            const consMapa = new Map();
            const calcMapa = new Map();
            const diasMapa = new Map();

            for (const l of ativos) {
                const p = prodMapa.get(l.itemCriadoId) || {qtd: 0, lancs: 0};
                p.qtd += l.quantidade;
                p.lancs += 1;
                prodMapa.set(l.itemCriadoId, p);

                const diaStr = l.dataHora.slice(0, 10);
                const d = diasMapa.get(diaStr) || {lancamentos: 0, itensProduzidos: 0, insumosConsumidos: 0};
                d.lancamentos += 1;
                d.itensProduzidos += l.quantidade;
                diasMapa.set(diaStr, d);

                if (!calcMapa.has(l.itemCriadoId)) calcMapa.set(l.itemCriadoId, new Map());
                const mapaItem = calcMapa.get(l.itemCriadoId);

                for (const c of l.itens) {
                    consMapa.set(c.insumoId, (consMapa.get(c.insumoId) || 0) + c.quantidade);
                    mapaItem.set(c.insumoId, (mapaItem.get(c.insumoId) || 0) + c.quantidade);
                    d.insumosConsumidos += c.quantidade;
                }
            }

            const producaoPorItem = [...prodMapa.entries()]
                .map(([itemId, info]) => {
                    const p = this.produtoPorId(itemId);
                    return {itemId, codigo: p.codigo, nome: p.nome, quantidade: info.qtd, lancamentos: info.lancs};
                })
                .sort((a, b) => b.quantidade - a.quantidade);

            const consumoPorInsumo = [...consMapa.entries()]
                .map(([insumoId, quantidade]) => {
                    const p = this.produtoPorId(insumoId);
                    return {insumoId, codigo: p.codigo, nome: p.nome, unidade: p.unidade, quantidade, saldoAtual: p.saldoAtual};
                })
                .sort((a, b) => b.quantidade - a.quantidade);

            const calculoPorItem = [];
            calcMapa.forEach((porInsumo, itemId) => {
                const item = this.produtoPorId(itemId);
                const produzido = prodMapa.get(itemId).qtd;
                porInsumo.forEach((qtd, insumoId) => {
                    const ins = this.produtoPorId(insumoId);
                    calculoPorItem.push({
                        itemId,
                        itemCodigo: item.codigo,
                        itemNome: item.nome,
                        itemProduzido: produzido,
                        insumoId,
                        insumoCodigo: ins.codigo,
                        insumoNome: ins.nome,
                        insumoConsumido: qtd,
                    });
                });
            });
            calculoPorItem.sort((a, b) => a.itemNome.localeCompare(b.itemNome, 'pt-BR')
                || a.insumoNome.localeCompare(b.insumoNome, 'pt-BR'));

            const porDia = [...diasMapa.entries()]
                .sort(([a], [b]) => a.localeCompare(b))
                .map(([data, vals]) => ({data, ...vals}));

            const entradas = movs.filter(m => m.tipo === 'ENTRADA').reduce((s, m) => s + m.delta, 0);
            const saidasAvulsas = movs.filter(m => m.tipo === 'SAIDA').reduce((s, m) => s - m.delta, 0);
            const estoqueDTO = estoque.map(p => this.produtoDTO(p));
            const produtosEmAlerta = estoqueDTO.filter(p => p.ativo && (p.situacao === 'NEGATIVO' || p.situacao === 'BAIXO')).length;

            let insumosConsumidos = 0;
            consMapa.forEach(q => { insumosConsumidos += q; });

            return {
                inicio: ini,
                fim,
                geradoEm: isoLocal(),
                totais: {
                    lancamentosAtivos: ativos.length,
                    itensProduzidos: ativos.reduce((s, l) => s + l.quantidade, 0),
                    insumosConsumidos,
                    estornados: todos.length - ativos.length,
                    entradas,
                    saidasAvulsas,
                    produtosEmAlerta,
                },
                producaoPorItem,
                consumoPorInsumo,
                calculoPorItem,
                porDia,
                lancamentos: todos.map(l => this.lancamentoDTO(l)),
                movimentacoes: movs.map(m => this.movimentacaoDTO(m)),
                estoque: estoqueDTO,
            };
        }

        // -------------------------------------------------------- backup JSON / SQL / HD
        snapshotAtual() {
            return {
                versao: VERSAO_SNAPSHOT,
                geradoEm: isoLocal(),
                produtos: [...this.produtos]
                    .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'))
                    .map(p => ({
                        codigo: p.codigo,
                        nome: p.nome,
                        tipo: p.tipo,
                        unidade: p.unidade,
                        saldoAtual: p.saldoAtual,
                        estoqueMinimo: p.estoqueMinimo,
                        ativo: p.ativo,
                        criadoEm: p.criadoEm,
                        receita: (p.receita || []).map(r => ({
                            insumoCodigo: this.produtoPorId(r.insumoId).codigo,
                            quantidadePorUnidade: r.quantidadePorUnidade,
                        })),
                    })),
                lancamentos: [...this.lancamentos]
                    .sort((a, b) => a.id - b.id)
                    .map(l => ({
                        id: l.id,
                        dataHora: l.dataHora,
                        itemCodigo: this.produtoPorId(l.itemCriadoId).codigo,
                        quantidade: l.quantidade,
                        operador: l.operador || null,
                        observacao: l.observacao || null,
                        adicionouAoEstoque: l.adicionouAoEstoque,
                        status: l.status,
                        estornadoEm: l.estornadoEm || null,
                        motivoEstorno: l.motivoEstorno || null,
                        itens: (l.itens || []).map(c => ({
                            insumoCodigo: this.produtoPorId(c.insumoId).codigo,
                            quantidade: c.quantidade,
                        })),
                    })),
                movimentacoes: [...this.movimentacoes]
                    .sort((a, b) => a.id - b.id)
                    .map(m => ({
                        dataHora: m.dataHora,
                        produtoCodigo: this.produtoPorId(m.produtoId).codigo,
                        tipo: m.tipo,
                        delta: m.delta,
                        saldoApos: m.saldoApos,
                        observacao: m.observacao || null,
                        lancamentoId: m.lancamentoId || null,
                    })),
            };
        }

        async restaurar(snap, confirmarSubstituicao = true) {
            if (!snap || !Array.isArray(snap.produtos)) {
                throw new ErroApi(422, 'Arquivo de backup inválido.');
            }
            if ((snap.versao || 1) > VERSAO_SNAPSHOT) {
                throw new ErroApi(422, `Backup gerado por uma versão mais nova do sistema (v${snap.versao}).`);
            }
            if (this.produtos.length > 0 && !confirmarSubstituicao) {
                throw new ErroApi(422, 'Já existem dados cadastrados neste navegador.');
            }

            const novosProdutos = [];
            const porCodigo = new Map();
            let seqP = 1;
            for (const pb of snap.produtos) {
                const p = {
                    id: seqP++,
                    codigo: pb.codigo,
                    nome: pb.nome,
                    tipo: pb.tipo,
                    unidade: pb.unidade || 'un',
                    saldoAtual: pb.saldoAtual || 0,
                    estoqueMinimo: pb.estoqueMinimo || 0,
                    ativo: pb.ativo !== false,
                    criadoEm: pb.criadoEm || isoLocal(),
                    receita: [],
                };
                novosProdutos.push(p);
                porCodigo.set(p.codigo, p);
            }
            const obrig = codigo => {
                const p = porCodigo.get(codigo);
                if (!p) throw new ErroApi(422, `Backup inconsistente: produto '${codigo}' não encontrado.`);
                return p;
            };
            for (const pb of snap.produtos) {
                if (!pb.receita || !pb.receita.length) continue;
                const item = obrig(pb.codigo);
                item.receita = pb.receita.map(r => ({
                    insumoId: obrig(r.insumoCodigo).id,
                    quantidadePorUnidade: r.quantidadePorUnidade,
                }));
            }

            const novosLancamentos = [];
            const mapaLanc = new Map();
            let seqL = 1;
            for (const lb of snap.lancamentos || []) {
                const novoId = seqL++;
                const lanc = {
                    id: novoId,
                    dataHora: lb.dataHora,
                    itemCriadoId: obrig(lb.itemCodigo).id,
                    quantidade: lb.quantidade,
                    operador: lb.operador || null,
                    observacao: lb.observacao || null,
                    adicionouAoEstoque: lb.adicionouAoEstoque !== false,
                    status: lb.status || 'ATIVO',
                    estornadoEm: lb.estornadoEm || null,
                    motivoEstorno: lb.motivoEstorno || null,
                    itens: (lb.itens || []).map(c => ({
                        insumoId: obrig(c.insumoCodigo).id,
                        quantidade: c.quantidade,
                    })),
                };
                novosLancamentos.push(lanc);
                mapaLanc.set(lb.id, novoId);
            }

            const novasMovs = [];
            let seqM = 1;
            for (const mb of snap.movimentacoes || []) {
                novasMovs.push({
                    id: seqM++,
                    dataHora: mb.dataHora,
                    produtoId: obrig(mb.produtoCodigo).id,
                    tipo: mb.tipo,
                    delta: mb.delta,
                    saldoApos: mb.saldoApos,
                    observacao: mb.observacao || null,
                    lancamentoId: mb.lancamentoId != null ? (mapaLanc.get(mb.lancamentoId) || null) : null,
                });
            }

            this.produtos = novosProdutos;
            this.lancamentos = novosLancamentos;
            this.movimentacoes = novasMovs;
            this.seq = {produto: seqP, lancamento: seqL, movimentacao: seqM};
            await this.persistir();
            return {
                produtos: novosProdutos.length,
                lancamentos: novosLancamentos.length,
                movimentacoes: novasMovs.length,
            };
        }

        gerarSqlDump() {
            const q = v => v === null || v === undefined ? 'NULL' : `'${String(v).replace(/\\/g, '\\\\').replace(/'/g, "''")}'`;
            const dt = iso => q(String(iso).replace('T', ' ').slice(0, 19));
            const snap = this.snapshotAtual();
            const linhas = [
                '-- Dump gerado pelo Kavika Estoque (compatível com MySQL / MariaDB)',
                'SET NAMES utf8mb4;',
                'CREATE DATABASE IF NOT EXISTS kavika_estoque CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;',
                'USE kavika_estoque;',
                '',
            ];
            snap.produtos.forEach((p, idx) => {
                const id = idx + 1;
                linhas.push(`INSERT INTO produto (id, codigo, nome, tipo, unidade, saldo_atual, estoque_minimo, ativo, criado_em, versao) VALUES (${id}, ${q(p.codigo)}, ${q(p.nome)}, ${q(p.tipo)}, ${q(p.unidade)}, ${p.saldoAtual}, ${p.estoqueMinimo}, ${p.ativo ? "b'1'" : "b'0'"}, ${dt(p.criadoEm)}, 0);`);
            });
            const idPorCod = new Map(snap.produtos.map((p, idx) => [p.codigo, idx + 1]));
            snap.produtos.forEach(p => {
                (p.receita || []).forEach(r => {
                    linhas.push(`INSERT INTO componente_receita (item_criado_id, insumo_id, quantidade_por_unidade) VALUES (${idPorCod.get(p.codigo)}, ${idPorCod.get(r.insumoCodigo)}, ${r.quantidadePorUnidade});`);
                });
            });
            snap.lancamentos.forEach(l => {
                linhas.push(`INSERT INTO lancamento_producao (id, data_hora, item_criado_id, quantidade, operador, observacao, adicionou_ao_estoque, status, estornado_em, motivo_estorno) VALUES (${l.id}, ${dt(l.dataHora)}, ${idPorCod.get(l.itemCodigo)}, ${l.quantidade}, ${q(l.operador)}, ${q(l.observacao)}, ${l.adicionouAoEstoque ? "b'1'" : "b'0'"}, ${q(l.status)}, ${l.estornadoEm ? dt(l.estornadoEm) : 'NULL'}, ${q(l.motivoEstorno)});`);
                (l.itens || []).forEach(c => {
                    linhas.push(`INSERT INTO consumo_insumo (lancamento_id, insumo_id, quantidade) VALUES (${l.id}, ${idPorCod.get(c.insumoCodigo)}, ${c.quantidade});`);
                });
            });
            snap.movimentacoes.forEach(m => {
                linhas.push(`INSERT INTO movimentacao (data_hora, produto_id, tipo, delta, saldo_apos, observacao, lancamento_id) VALUES (${dt(m.dataHora)}, ${idPorCod.get(m.produtoCodigo)}, ${q(m.tipo)}, ${m.delta}, ${m.saldoApos}, ${q(m.observacao)}, ${m.lancamentoId || 'NULL'});`);
            });
            return linhas.join('\n') + '\n';
        }

        async permissaoHd(solicitar = false) {
            if (!this.hdHandle) return null;
            try {
                let perm = await this.hdHandle.queryPermission({mode: 'readwrite'});
                if (perm !== 'granted' && solicitar) {
                    perm = await this.hdHandle.requestPermission({mode: 'readwrite'});
                }
                return perm;
            } catch {
                return 'denied';
            }
        }

        async gravarArquivoEmPasta(dirHandle, segmentos, conteudo) {
            let atual = dirHandle;
            for (let i = 0; i < segmentos.length - 1; i++) {
                atual = await atual.getDirectoryHandle(segmentos[i], {create: true});
            }
            const fh = await atual.getFileHandle(segmentos[segmentos.length - 1], {create: true});
            const w = await fh.createWritable();
            await w.write(conteudo);
            await w.close();
        }

        async lerArquivoExistente(dirHandle) {
            for (const caminho of [['backup', 'kavika-ultimo.json'], ['kavika-ultimo.json']]) {
                try {
                    let atual = dirHandle;
                    for (let i = 0; i < caminho.length - 1; i++) {
                        atual = await atual.getDirectoryHandle(caminho[i], {create: false});
                    }
                    const fh = await atual.getFileHandle(caminho[caminho.length - 1], {create: false});
                    const file = await fh.getFile();
                    return JSON.parse(await file.text());
                } catch { /* tenta próximo */ }
            }
            return null;
        }

        async vincularPastaHd() {
            if (typeof window === 'undefined' || !window.showDirectoryPicker) {
                throw new ErroApi(422, 'Seu navegador não suporta gravação direta em pasta do HD (use Chrome ou Edge no computador, ou baixe a cópia .json manualmente).');
            }
            const handle = await window.showDirectoryPicker({id: 'kavika-estoque-hd', mode: 'readwrite'});
            this.hdHandle = handle;
            await this.storage.salvarMeta('hdHandle', handle);

            let restaurado = null;
            if (!this.produtos.length) {
                const existente = await this.lerArquivoExistente(handle);
                if (existente && Array.isArray(existente.produtos) && existente.produtos.length) {
                    restaurado = await this.restaurar(existente, true);
                }
            }
            const res = await this.executarBackupHd(true);
            return {...res, restaurado};
        }

        async desvincularPastaHd() {
            this.hdHandle = null;
            this.ultimoErro = null;
            await this.storage.salvarMeta('hdHandle', null);
            await this.storage.salvarMeta('ultimoErro', null);
            return this.statusBackup();
        }

        async executarBackupHd(solicitarPermissao = false) {
            const agora = isoLocal();
            const jsonBytes = JSON.stringify(this.snapshotAtual(), null, 2);
            const hoje = dataISO();
            let caminhoJson = 'Navegador (IndexedDB)';
            let caminhoPlanilha = 'Download sob demanda';

            if (this.hdHandle) {
                const perm = await this.permissaoHd(solicitarPermissao);
                if (perm !== 'granted') {
                    this.ultimoErro = 'Clique em "Reautorizar pasta no HD" para continuar salvando automático no disco.';
                    await this.storage.salvarMeta('ultimoErro', this.ultimoErro);
                    throw new ErroApi(422, this.ultimoErro);
                }
                try {
                    await this.gravarArquivoEmPasta(this.hdHandle, ['backup', 'kavika-ultimo.json'], jsonBytes);
                    await this.gravarArquivoEmPasta(this.hdHandle, ['backup', 'snapshots', `kavika-${hoje}.json`], jsonBytes);
                    const xlsxBuf = await gerarPlanilhaExcel(this.gerarRelatorio(hoje, hoje), this.excelLib);
                    await this.gravarArquivoEmPasta(this.hdHandle, ['relatorios', `relatorio-${hoje}.xlsx`], xlsxBuf);
                    caminhoJson = `${this.hdHandle.name}\\backup\\kavika-ultimo.json`;
                    caminhoPlanilha = `${this.hdHandle.name}\\relatorios\\relatorio-${hoje}.xlsx`;
                    this.ultimoErro = null;
                } catch (e) {
                    this.ultimoErro = `Erro ao gravar no HD: ${e.message}`;
                    await this.storage.salvarMeta('ultimoErro', this.ultimoErro);
                    throw new ErroApi(500, this.ultimoErro);
                }
            }

            this.ultimoBackup = agora;
            await this.storage.salvarMeta('ultimoBackup', agora);
            await this.storage.salvarMeta('ultimoErro', this.ultimoErro);
            return {quando: agora, arquivoJson: caminhoJson, planilhaDoDia: caminhoPlanilha};
        }

        async statusBackup() {
            const perm = this.hdHandle ? await this.permissaoHd(false) : null;
            const hdDisponivel = typeof window !== 'undefined' && typeof window.showDirectoryPicker === 'function';
            return {
                modo: 'web',
                pasta: this.hdHandle ? `Pasta no HD: ${this.hdHandle.name}` : 'Navegador (IndexedDB persistente — vincule uma pasta no HD abaixo)',
                existeBackup: this.produtos.length > 0 || Boolean(this.ultimoBackup),
                ultimoBackupNestaSessao: this.ultimoBackup,
                ultimoErro: this.ultimoErro,
                habilitado: true,
                hdDisponivel,
                hdVinculado: Boolean(this.hdHandle),
                hdNome: this.hdHandle ? this.hdHandle.name : null,
                hdPermissao: perm,
            };
        }

        // -------------------------------------------------------- roteador REST compatível
        async request(url, opcoes = {}) {
            await this.iniciar();
            const parsed = new URL(url, 'http://local');
            const path = parsed.pathname;
            const params = parsed.searchParams;
            const method = (opcoes.method || 'GET').toUpperCase();
            const body = opcoes.json !== undefined
                ? opcoes.json
                : (typeof opcoes.body === 'string' ? JSON.parse(opcoes.body) : opcoes.body);

            if (path === '/api/sistema/info' && method === 'GET') {
                return {
                    nome: 'Kavika Estoque',
                    modo: 'web',
                    permitirSaldoNegativo: this.config.permitirSaldoNegativo,
                    pastaDados: this.hdHandle ? this.hdHandle.name : 'IndexedDB',
                    agora: isoLocal(),
                };
            }
            if (path === '/api/sistema/config' && method === 'POST') {
                this.config.permitirSaldoNegativo = Boolean(body.permitirSaldoNegativo);
                await this.storage.salvarMeta('config', this.config);
                return {permitirSaldoNegativo: this.config.permitirSaldoNegativo};
            }

            if (path === '/api/produtos' && method === 'GET') return this.listarProdutos(params);
            if (path === '/api/produtos' && method === 'POST') return this.criarProduto(body);
            let m = /^\/api\/produtos\/(\d+)$/.exec(path);
            if (m && method === 'GET') return this.obterProduto(m[1]);
            if (m && method === 'PUT') return this.atualizarProduto(m[1], body);
            m = /^\/api\/produtos\/(\d+)\/ativo$/.exec(path);
            if (m && method === 'PATCH') return this.alterarAtivo(m[1], params.get('valor') === 'true');

            if (path === '/api/producoes' && method === 'GET') return this.listarProducoes(params);
            if (path === '/api/producoes' && method === 'POST') return this.registrarProducao(body);
            m = /^\/api\/producoes\/(\d+)\/estorno$/.exec(path);
            if (m && method === 'POST') return this.estornarProducao(m[1], body);

            if (path === '/api/movimentacoes' && method === 'GET') return this.listarMovimentacoes(params);
            if (path === '/api/movimentacoes' && method === 'POST') return this.registrarMovManual(body);

            if (path === '/api/relatorios/periodo' && method === 'GET') {
                return this.gerarRelatorio(params.get('inicio'), params.get('fim'));
            }
            if (path === '/api/relatorios/excel' && method === 'GET') {
                const {ini, fim} = validarIntervalo(params.get('inicio'), params.get('fim'));
                const rel = this.gerarRelatorio(ini, fim);
                const buf = await gerarPlanilhaExcel(rel, this.excelLib);
                const nome = ini === fim ? `kavika-relatorio-${ini}.xlsx` : `kavika-relatorio-${ini}_a_${fim}.xlsx`;
                return respostaBlob(buf, 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', nome);
            }

            if (path === '/api/backup/status' && method === 'GET') return this.statusBackup();
            if (path === '/api/backup/agora' && method === 'POST') return this.executarBackupHd(true);
            if (path === '/api/backup/vincular-hd' && method === 'POST') return this.vincularPastaHd();
            if (path === '/api/backup/reautorizar-hd' && method === 'POST') return this.executarBackupHd(true);
            if (path === '/api/backup/desvincular-hd' && method === 'POST') return this.desvincularPastaHd();
            if (path === '/api/backup/snapshot' && method === 'GET') {
                const json = JSON.stringify(this.snapshotAtual(), null, 2);
                return respostaBlob(json, 'application/json;charset=utf-8', `kavika-backup-${dataISO()}.json`);
            }
            if (path === '/api/backup/sql' && method === 'GET') {
                return respostaBlob(this.gerarSqlDump(), 'application/sql;charset=utf-8', `kavika-mysql-${dataISO()}.sql`);
            }
            if (path === '/api/backup/restaurar' && method === 'POST') {
                let texto;
                if (body && typeof body.get === 'function') {
                    const arq = body.get('arquivo');
                    if (!arq) throw new ErroApi(422, 'Selecione o arquivo de backup (.json).');
                    texto = await arq.text();
                } else {
                    texto = typeof body === 'string' ? body : JSON.stringify(body);
                }
                let snap;
                try {
                    snap = JSON.parse(texto);
                } catch {
                    throw new ErroApi(422, 'O arquivo não é um backup válido do Kavika Estoque.');
                }
                return this.restaurar(snap, true);
            }

            throw new ErroApi(404, `Endpoint não encontrado: ${method} ${path}`);
        }
    }

    const instancia = new MotorLocalKavika();
    const exportado = {
        MotorLocalKavika,
        gerarPlanilhaExcel,
        request: (url, opcoes) => instancia.request(url, opcoes),
        statusBackup: () => instancia.statusBackup(),
    };

    root.KavikaLocalApi = exportado;
    if (typeof module !== 'undefined' && module.exports) {
        module.exports = exportado;
    }
})(typeof globalThis !== 'undefined' ? globalThis : this);
