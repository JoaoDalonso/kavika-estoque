'use strict';

/* =====================================================================
   Kavika Estoque - front-end (JavaScript puro, sem dependências).
   Toda a regra de negócio fica no back-end (Spring); aqui só há
   apresentação, pré-visualização do cálculo e um rascunho local do
   formulário (localStorage) para não perder o que estava sendo digitado.
   ===================================================================== */

// ------------------------------------------------------------ utilitários
const $ = (sel, raiz = document) => raiz.querySelector(sel);
const $$ = (sel, raiz = document) => [...raiz.querySelectorAll(sel)];
const pad = n => String(n).padStart(2, '0');
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'}[c]));
const fmtN = n => Number(n ?? 0).toLocaleString('pt-BR');
const fmtDec = n => Number(n ?? 0).toLocaleString('pt-BR', {minimumFractionDigits: 2, maximumFractionDigits: 2});
const fmtData = iso => new Date(iso).toLocaleDateString('pt-BR');
const fmtHora = iso => new Date(iso).toLocaleTimeString('pt-BR', {hour: '2-digit', minute: '2-digit'});
const fmtDataHora = iso => `${fmtData(iso)} ${fmtHora(iso)}`;
const dataISO = d => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const hojeISO = () => dataISO(new Date());
const somaDias = (d, n) => { const x = new Date(d); x.setDate(x.getDate() + n); return x; };
const debounce = (fn, ms) => { let t; return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); }; };

function toast(msg, tipo = '') {
    const el = document.createElement('div');
    el.className = `toast ${tipo}`;
    el.textContent = msg;
    $('#toasts').appendChild(el);
    setTimeout(() => el.remove(), tipo === 'erro' ? 7000 : 3500);
}

const usaMotorLocal = () => Boolean(window.KavikaLocalApi) && (
    document.documentElement.dataset.modo === 'web'
    || location.protocol === 'file:'
    || location.hostname.endsWith('github.io')
);

async function api(url, opcoes = {}) {
    if (usaMotorLocal()) {
        return window.KavikaLocalApi.request(url, opcoes);
    }
    const init = {...opcoes};
    if (init.json !== undefined) {
        init.method = init.method || 'POST';
        init.headers = {'Content-Type': 'application/json'};
        init.body = JSON.stringify(init.json);
        delete init.json;
    }
    let resp;
    try {
        resp = await fetch(url, init);
    } catch (e) {
        throw new Error('Sem conexão com o servidor local. O sistema Kavika Estoque está aberto?');
    }
    if (!resp.ok) {
        let msg = `Erro ${resp.status}`;
        try {
            const j = await resp.json();
            msg = j.detail || j.message || j.error || msg;
        } catch { /* sem corpo */ }
        throw new Error(msg);
    }
    const tipo = resp.headers.get('content-type') || '';
    return tipo.includes('json') ? resp.json() : resp;
}

async function baixar(url, nomePadrao) {
    const resp = usaMotorLocal() ? await window.KavikaLocalApi.request(url) : await api(url);
    const blob = await resp.blob();
    const disp = resp.headers.get('content-disposition') || '';
    const m = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(disp);
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = m ? decodeURIComponent(m[1]) : nomePadrao;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 2000);
}

async function acao(botao, fn) {
    if (botao) botao.disabled = true;
    try {
        return await fn();
    } catch (e) {
        toast(e.message, 'erro');
    } finally {
        if (botao) botao.disabled = false;
    }
}

// ------------------------------------------------------------ estado
const estado = {
    produtos: [],          // ativos, com receita
    sistema: {permitirSaldoNegativo: true},
    autoReceita: true,     // linhas de insumo seguem a receita × quantidade
    estorno: null,
    movimento: null,
    editando: null,
};
const itens = () => estado.produtos.filter(p => p.tipo === 'ITEM_CRIADO');
const insumos = () => estado.produtos.filter(p => p.tipo === 'INSUMO');
const produtoPorId = id => estado.produtos.find(p => p.id === Number(id));

// ------------------------------------------------------------ abas
function mostrarAba(nome) {
    $$('.aba').forEach(b => b.classList.toggle('ativa', b.dataset.aba === nome));
    $$('.painel').forEach(p => p.classList.toggle('oculto', p.id !== `aba-${nome}`));
    if (nome === 'lancar') carregarHoje();
    if (nome === 'estoque') carregarEstoque();
    if (nome === 'historico') carregarHistorico();
    if (nome === 'relatorios') carregarBackupStatus();
    localStorage.setItem('kavika.aba', nome);
}

// ------------------------------------------------------------ linhas de insumo (reutilizável)
function opcoesInsumos(selecionado) {
    return '<option value="">Selecione o insumo…</option>' + insumos().map(i =>
        `<option value="${i.id}" ${Number(selecionado) === i.id ? 'selected' : ''}>${esc(i.codigo)} — ${esc(i.nome)} (saldo ${fmtN(i.saldoAtual)})</option>`).join('');
}

function adicionarLinha(container, {insumoId = '', quantidade = 1} = {}, aoMudar = () => {}) {
    const div = document.createElement('div');
    div.className = 'linha-insumo';
    div.innerHTML = `
        <select class="ins-sel" aria-label="Insumo">${opcoesInsumos(insumoId)}</select>
        <input class="ins-qtd" type="number" min="1" value="${quantidade}" aria-label="Quantidade">
        <button type="button" class="remover" title="Remover" aria-label="Remover">✕</button>`;
    $('.ins-sel', div).addEventListener('change', () => aoMudar(true));
    $('.ins-qtd', div).addEventListener('input', () => aoMudar(true));
    $('.remover', div).addEventListener('click', () => { div.remove(); aoMudar(true); });
    container.appendChild(div);
    return div;
}

function lerLinhas(container) {
    return $$('.linha-insumo', container)
        .map(l => ({insumoId: Number($('.ins-sel', l).value) || null, quantidade: parseInt($('.ins-qtd', l).value, 10) || 0}))
        .filter(l => l.insumoId && l.quantidade > 0);
}

// ------------------------------------------------------------ LANÇAR PRODUÇÃO
function preencherItens() {
    const sel = $('#p-item');
    const atual = sel.value;
    sel.innerHTML = '<option value="">Selecione o item criado…</option>' + itens().map(i =>
        `<option value="${i.id}">${esc(i.codigo)} — ${esc(i.nome)} (estoque ${fmtN(i.saldoAtual)})</option>`).join('');
    sel.value = atual;
}

function aplicarReceita() {
    const item = produtoPorId($('#p-item').value);
    const qtd = parseInt($('#p-qtd').value, 10) || 1;
    const cont = $('#p-insumos');
    cont.innerHTML = '';
    if (item && item.receita.length) {
        item.receita.forEach(r => adicionarLinha(cont, {insumoId: r.insumoId, quantidade: r.quantidadePorUnidade * qtd}, mudouLinha));
        estado.autoReceita = true;
    } else {
        adicionarLinha(cont, {}, mudouLinha);
        estado.autoReceita = false;
    }
    atualizarCalculo();
}

function mudouLinha(manual) {
    if (manual) estado.autoReceita = false;
    atualizarCalculo();
    salvarRascunho();
}

function atualizarCalculo() {
    const alvo = $('#calculo-conteudo');
    const item = produtoPorId($('#p-item').value);
    const qtd = parseInt($('#p-qtd').value, 10) || 0;
    const linhas = lerLinhas($('#p-insumos'));
    const btn = $('#btn-registrar');
    btn.disabled = false;
    $('#btn-receita').disabled = !(item && item.receita.length);

    if (!item || qtd < 1) {
        alvo.className = 'vazio';
        alvo.textContent = 'Escolha o item criado e informe a quantidade produzida.';
        return;
    }
    // consolida insumos repetidos
    const consumo = new Map();
    linhas.forEach(l => consumo.set(l.insumoId, (consumo.get(l.insumoId) || 0) + l.quantidade));
    const somaEstoque = $('#p-estoque').checked;

    let html = `<div class="calc-linha destaque"><span>${fmtN(qtd)} × ${esc(item.nome)}
        <small>${somaEstoque ? `Estoque: ${fmtN(item.saldoAtual)} → ${fmtN(item.saldoAtual + qtd)}` : 'Somente produção do dia (não altera o estoque do item)'}</small></span>
        <span class="pos">+${fmtN(qtd)}</span></div>`;
    let total = 0, faltando = [];
    consumo.forEach((q, id) => {
        const ins = produtoPorId(id);
        if (!ins) return;
        total += q;
        const apos = ins.saldoAtual - q;
        if (apos < 0) faltando.push(ins.nome);
        html += `<div class="calc-linha"><span>${esc(ins.nome)}
            <small>Saldo: ${fmtN(ins.saldoAtual)} → <b class="${apos < 0 ? 'neg' : ''}">${fmtN(apos)}</b> · ${fmtDec(q / qtd)} ${esc(ins.unidade)} por item criado</small></span>
            <span class="neg">−${fmtN(q)}</span></div>`;
    });
    html += `<div class="calc-linha destaque"><span>Total de insumos usados</span><span>${fmtN(total)}</span></div>`;
    if (!consumo.size) {
        html += '<div class="aviso-box">Informe ao menos um insumo usado.</div>';
    }
    if (faltando.length) {
        if (estado.sistema.permitirSaldoNegativo) {
            html += `<div class="aviso-box">⚠ Saldo insuficiente registrado de: <b>${esc(faltando.join(', '))}</b>. O lançamento será aceito e o saldo ficará negativo (confira as entradas de estoque).</div>`;
        } else {
            html += `<div class="erro-box">⛔ Estoque insuficiente de: <b>${esc(faltando.join(', '))}</b>. Registre a entrada antes.</div>`;
            btn.disabled = true;
        }
    }
    alvo.className = '';
    alvo.innerHTML = html;
}

function dadosFormulario() {
    return {
        operador: $('#p-operador').value,
        item: $('#p-item').value,
        qtd: $('#p-qtd').value,
        obs: $('#p-obs').value,
        estoque: $('#p-estoque').checked,
        auto: estado.autoReceita,
        linhas: lerLinhas($('#p-insumos')),
    };
}

function salvarRascunho() {
    localStorage.setItem('kavika.rascunho', JSON.stringify(dadosFormulario()));
}

function restaurarRascunho() {
    try {
        const r = JSON.parse(localStorage.getItem('kavika.rascunho') || 'null');
        if (r && r.item && produtoPorId(r.item)) {
            $('#p-operador').value = r.operador || '';
            $('#p-item').value = r.item;
            $('#p-qtd').value = r.qtd || 1;
            $('#p-obs').value = r.obs || '';
            $('#p-estoque').checked = r.estoque !== false;
            const cont = $('#p-insumos');
            cont.innerHTML = '';
            const validas = (r.linhas || []).filter(l => produtoPorId(l.insumoId));
            validas.forEach(l => adicionarLinha(cont, l, mudouLinha));
            if (!validas.length) adicionarLinha(cont, {}, mudouLinha);
            estado.autoReceita = !!r.auto;
            atualizarCalculo();
            return;
        }
    } catch { /* rascunho inválido: ignora */ }
    $('#p-operador').value = localStorage.getItem('kavika.operador') || '';
    aplicarReceita();
}

function limparFormulario(manterItem = true) {
    const item = $('#p-item').value;
    $('#p-qtd').value = 1;
    $('#p-obs').value = '';
    $('#p-datahora').value = '';
    $('#p-estoque').checked = true;
    if (!manterItem) $('#p-item').value = '';
    else $('#p-item').value = item;
    localStorage.removeItem('kavika.rascunho');
    aplicarReceita();
}

function guardarOperador(nome) {
    if (!nome) return;
    localStorage.setItem('kavika.operador', nome);
    const lista = JSON.parse(localStorage.getItem('kavika.operadores') || '[]').filter(n => n !== nome);
    lista.unshift(nome);
    localStorage.setItem('kavika.operadores', JSON.stringify(lista.slice(0, 15)));
    carregarOperadores();
}

function carregarOperadores() {
    const lista = JSON.parse(localStorage.getItem('kavika.operadores') || '[]');
    $('#lista-operadores').innerHTML = lista.map(n => `<option value="${esc(n)}">`).join('');
}

async function registrarProducao(ev) {
    ev.preventDefault();
    const itensUsados = lerLinhas($('#p-insumos'));
    if (!itensUsados.length) return toast('Informe ao menos um insumo usado.', 'erro');
    const operador = $('#p-operador').value.trim();
    const dh = $('#p-datahora').value;
    const payload = {
        itemCriadoId: Number($('#p-item').value),
        quantidade: parseInt($('#p-qtd').value, 10),
        operador: operador || null,
        observacao: $('#p-obs').value.trim() || null,
        adicionarAoEstoque: $('#p-estoque').checked,
        dataHora: dh ? `${dh}:00` : null,
        itens: itensUsados.map(l => ({insumoId: l.insumoId, quantidade: l.quantidade})),
    };
    await acao($('#btn-registrar'), async () => {
        const r = await api('/api/producoes', {json: payload});
        guardarOperador(operador);
        toast(`Produção #${r.id} registrada: ${fmtN(r.quantidade)} × ${r.itemCriadoNome}`, 'ok');
        await carregarProdutos();
        limparFormulario(true);
        carregarHoje();
        carregarBackupPill();
    });
}

async function carregarHoje() {
    const hoje = hojeISO();
    const r = await api(`/api/relatorios/periodo?inicio=${hoje}&fim=${hoje}`).catch(e => { toast(e.message, 'erro'); return null; });
    if (!r) return;
    const t = r.totais;
    $('#cards-hoje').innerHTML = `
        <div class="card-kpi"><span>Lançamentos hoje</span><strong>${fmtN(t.lancamentosAtivos)}</strong></div>
        <div class="card-kpi verde"><span>Itens criados hoje</span><strong>${fmtN(t.itensProduzidos)}</strong></div>
        <div class="card-kpi amarelo"><span>Insumos consumidos hoje</span><strong>${fmtN(t.insumosConsumidos)}</strong></div>
        <div class="card-kpi ${t.produtosEmAlerta ? 'vermelho' : ''}"><span>Produtos em alerta de estoque</span><strong>${fmtN(t.produtosEmAlerta)}</strong></div>`;
    $('#tb-hoje').innerHTML = tabelaLancamentos(r.lancamentos, true);
}

function tabelaLancamentos(lista, comAcoes) {
    if (!lista.length) return '<tbody><tr><td class="vazio">Nenhum lançamento no período.</td></tr></tbody>';
    const linhas = lista.map(l => {
        const est = l.status === 'ESTORNADO';
        const insumosTxt = l.itens.map(i => `<span class="badge cinza">${esc(i.insumoNome)} ×${fmtN(i.quantidade)}</span>`).join(' ');
        return `<tr class="${est ? 'estornado' : ''}">
            <td>#${l.id}</td><td>${comAcoes ? fmtHora(l.dataHora) : fmtDataHora(l.dataHora)}</td>
            <td><b>${esc(l.itemCriadoNome)}</b><div class="sub">${esc(l.itemCriadoCodigo)}${l.adicionouAoEstoque ? '' : ' · não somou ao estoque'}</div></td>
            <td class="num">${fmtN(l.quantidade)}</td><td>${esc(l.operador || '—')}</td>
            <td>${insumosTxt}<div class="sub">${l.observacao ? esc(l.observacao) : ''}${est ? ` <b>Estornado: ${esc(l.motivoEstorno)}</b>` : ''}</div></td>
            <td class="num">${fmtN(l.totalInsumos)}</td>
            <td class="acoes-cel">${est ? '<span class="badge negativo">Estornado</span>' : `<button class="btn mini" data-estornar="${l.id}">Estornar</button>`}</td></tr>`;
    }).join('');
    return `<thead><tr><th>Nº</th><th>${comAcoes ? 'Hora' : 'Data/hora'}</th><th>Item criado</th><th class="num">Qtd</th><th>Operador</th><th>Insumos usados</th><th class="num">Total insumos</th><th></th></tr></thead><tbody>${linhas}</tbody>`;
}

function abrirEstorno(id) {
    estado.estorno = id;
    $('#dlg-estorno-info').textContent = `Os insumos do lançamento #${id} voltam ao estoque e o item criado é retirado.`;
    $('#x-motivo').value = '';
    $('#dlg-estorno').showModal();
    $('#x-motivo').focus();
}

function atualizarBoasVindas() {
    const vazio = !itens().length || !insumos().length;
    $('#boas-vindas')?.classList.toggle('oculto', !vazio);
}

// ------------------------------------------------------------ ESTOQUE
async function carregarProdutos() {
    estado.produtos = await api('/api/produtos');
    preencherItens();
    atualizarBoasVindas();
    $$('#p-insumos .linha-insumo').forEach(l => {
        const sel = $('.ins-sel', l);
        const v = sel.value;
        sel.innerHTML = opcoesInsumos(v);
        sel.value = v;
    });
    atualizarCalculo();
}

async function carregarEstoque() {
    const p = new URLSearchParams();
    if ($('#e-tipo').value) p.set('tipo', $('#e-tipo').value);
    if ($('#e-busca').value.trim()) p.set('busca', $('#e-busca').value.trim());
    if ($('#e-inativos').checked) p.set('incluirInativos', 'true');
    try {
        const lista = await api(`/api/produtos?${p}`);
        $('#tb-estoque').innerHTML = lista.length ? `
            <thead><tr><th>Código</th><th>Produto</th><th>Tipo</th><th class="num">Saldo</th><th class="num">Mínimo</th><th>Situação</th><th></th></tr></thead>
            <tbody>${lista.map(linhaProduto).join('')}</tbody>` :
            '<tbody><tr><td class="vazio">Nenhum produto cadastrado. Clique em “Novo produto”.</td></tr></tbody>';
    } catch (e) { toast(e.message, 'erro'); }
}

function linhaProduto(p) {
    const sit = {OK: ['ok', 'OK'], BAIXO: ['baixo', 'Estoque baixo'], NEGATIVO: ['negativo', 'Saldo negativo']}[p.situacao];
    const receita = p.receita.length ? `<div class="sub">Receita: ${p.receita.map(r => `${esc(r.insumoNome)} ×${r.quantidadePorUnidade}`).join(', ')}</div>` : '';
    return `<tr class="${p.ativo ? '' : 'estornado'}">
        <td>${esc(p.codigo)}</td><td><b>${esc(p.nome)}</b>${receita}</td><td>${esc(p.tipoDescricao)}</td>
        <td class="num ${p.saldoAtual < 0 ? 'neg' : ''}"><b>${fmtN(p.saldoAtual)}</b> ${esc(p.unidade)}</td>
        <td class="num">${fmtN(p.estoqueMinimo)}</td>
        <td class="sem-risco">${p.ativo ? `<span class="badge ${sit[0]}">${sit[1]}</span>` : '<span class="badge cinza">Inativo</span>'}</td>
        <td class="acoes-cel" style="white-space:nowrap">
            ${p.ativo ? `<button class="btn mini" data-mov="ENTRADA" data-id="${p.id}">＋ Entrada</button>
            <button class="btn mini" data-mov="SAIDA" data-id="${p.id}">− Saída</button>
            <button class="btn mini" data-mov="AJUSTE" data-id="${p.id}">Contagem</button>` : ''}
            <button class="btn mini" data-editar="${p.id}">Editar</button>
            <button class="btn mini" data-ativo="${p.ativo ? 'false' : 'true'}" data-id="${p.id}">${p.ativo ? 'Inativar' : 'Reativar'}</button>
        </td></tr>`;
}

async function abrirMovimento(tipo, id) {
    const p = await api(`/api/produtos/${id}`);
    estado.movimento = {tipo, produto: p};
    const titulos = {ENTRADA: 'Entrada de estoque', SAIDA: 'Saída de estoque', AJUSTE: 'Contagem de inventário (ajuste)'};
    $('#dlg-mov-titulo').textContent = `${titulos[tipo]} — ${p.nome}`;
    $('#dlg-mov-info').textContent = `Saldo atual: ${fmtN(p.saldoAtual)} ${p.unidade}`;
    $('#dlg-mov-rotulo').textContent = tipo === 'AJUSTE' ? 'Saldo contado (novo saldo)' : 'Quantidade';
    const q = $('#m-qtd');
    q.min = tipo === 'AJUSTE' ? 0 : 1;
    q.value = tipo === 'AJUSTE' ? p.saldoAtual : '';
    $('#m-obs').value = '';
    $('#dlg-mov').showModal();
    q.focus();
    q.select();
}

function abrirProduto(p = null, tipoPadrao = 'INSUMO') {
    estado.editando = p;
    $('#dlg-produto-titulo').textContent = p ? `Editar — ${p.nome}` : 'Novo produto';
    $('#f-codigo').value = p?.codigo || '';
    $('#f-nome').value = p?.nome || '';
    $('#f-tipo').value = p?.tipo || tipoPadrao;
    $('#f-tipo').disabled = !!p;
    $('#f-unidade').value = p?.unidade || 'un';
    $('#f-minimo').value = p?.estoqueMinimo ?? 0;
    $('#f-saldo').value = 0;
    $('#f-saldo-wrap').classList.toggle('oculto', !!p);
    const rc = $('#f-receita');
    rc.innerHTML = '';
    (p?.receita || []).forEach(r => adicionarLinha(rc, {insumoId: r.insumoId, quantidade: r.quantidadePorUnidade}));
    alternarReceita();
    $('#dlg-produto').showModal();
    $('#f-codigo').focus();
}

function alternarReceita() {
    $('#f-receita-wrap').classList.toggle('oculto', $('#f-tipo').value !== 'ITEM_CRIADO');
}

async function salvarProduto(ev) {
    ev.preventDefault();
    const tipo = $('#f-tipo').value;
    const payload = {
        codigo: $('#f-codigo').value.trim(),
        nome: $('#f-nome').value.trim(),
        tipo,
        unidade: $('#f-unidade').value.trim() || 'un',
        estoqueMinimo: parseInt($('#f-minimo').value, 10) || 0,
        saldoInicial: estado.editando ? null : (parseInt($('#f-saldo').value, 10) || 0),
        receita: tipo === 'ITEM_CRIADO'
            ? lerLinhas($('#f-receita')).map(l => ({insumoId: l.insumoId, quantidadePorUnidade: l.quantidade})) : null,
    };
    try {
        if (estado.editando) await api(`/api/produtos/${estado.editando.id}`, {method: 'PUT', json: payload});
        else await api('/api/produtos', {json: payload});
        $('#dlg-produto').close();
        toast('Produto salvo.', 'ok');
        await carregarProdutos();
        carregarEstoque();
        aplicarSeNecessario();
    } catch (e) { toast(e.message, 'erro'); }
}

function aplicarSeNecessario() {
    if (estado.autoReceita) aplicarReceita();
}

// ------------------------------------------------------------ HISTÓRICO
async function carregarHistorico() {
    const ini = $('#h-inicio').value || hojeISO();
    const fim = $('#h-fim').value || ini;
    try {
        if ($('#h-visao').value === 'lancamentos') {
            const l = await api(`/api/producoes?inicio=${ini}&fim=${fim}`);
            $('#tb-historico').innerHTML = tabelaLancamentos(l, false);
        } else {
            const m = await api(`/api/movimentacoes?inicio=${ini}&fim=${fim}`);
            $('#tb-historico').innerHTML = m.length ? `<thead><tr><th>Data/hora</th><th>Produto</th><th>Tipo</th><th class="num">Variação</th><th class="num">Saldo após</th><th>Observação</th></tr></thead>
                <tbody>${m.map(x => `<tr><td>${fmtDataHora(x.dataHora)}</td><td><b>${esc(x.produtoNome)}</b><div class="sub">${esc(x.produtoCodigo)}</div></td>
                <td>${esc(x.tipoDescricao)}</td><td class="num ${x.delta < 0 ? 'neg' : 'pos'}">${x.delta > 0 ? '+' : ''}${fmtN(x.delta)}</td>
                <td class="num ${x.saldoApos < 0 ? 'neg' : ''}">${fmtN(x.saldoApos)}</td><td>${esc(x.observacao || '')}${x.lancamentoId ? ` <span class="sub">(lanç. #${x.lancamentoId})</span>` : ''}</td></tr>`).join('')}</tbody>` :
                '<tbody><tr><td class="vazio">Nenhuma movimentação no período.</td></tr></tbody>';
        }
    } catch (e) { toast(e.message, 'erro'); }
}

// ------------------------------------------------------------ RELATÓRIOS
function atalhoPeriodo(nome) {
    const hoje = new Date();
    let ini = hoje, fim = hoje;
    if (nome === 'ontem') ini = fim = somaDias(hoje, -1);
    if (nome === 'semana') ini = somaDias(hoje, -6);
    if (nome === 'mes') ini = new Date(hoje.getFullYear(), hoje.getMonth(), 1);
    $('#r-inicio').value = dataISO(ini);
    $('#r-fim').value = dataISO(fim);
}

const periodoRelatorio = () => {
    const ini = $('#r-inicio').value || hojeISO();
    return {ini, fim: $('#r-fim').value || ini};
};

async function verRelatorio() {
    const {ini, fim} = periodoRelatorio();
    const r = await api(`/api/relatorios/periodo?inicio=${ini}&fim=${fim}`);
    const t = r.totais;
    const tabela = (cab, corpo, rodape = '') => `<div class="tabela-wrap"><table><thead><tr>${cab}</tr></thead><tbody>${corpo}</tbody>${rodape ? `<tfoot>${rodape}</tfoot>` : ''}</table></div>`;
    const soma = (arr, f) => arr.reduce((a, x) => a + f(x), 0);
    $('#relatorio-conteudo').className = '';
    $('#relatorio-conteudo').innerHTML = `
        <div class="cards">
            <div class="card-kpi"><span>Lançamentos</span><strong>${fmtN(t.lancamentosAtivos)}</strong></div>
            <div class="card-kpi verde"><span>Itens criados</span><strong>${fmtN(t.itensProduzidos)}</strong></div>
            <div class="card-kpi amarelo"><span>Insumos consumidos</span><strong>${fmtN(t.insumosConsumidos)}</strong></div>
            <div class="card-kpi"><span>Entradas / Saídas avulsas</span><strong>${fmtN(t.entradas)} / ${fmtN(t.saidasAvulsas)}</strong></div>
        </div>
        <h3>Produção por item criado</h3>
        ${r.producaoPorItem.length ? tabela('<th>Código</th><th>Item</th><th class="num">Produzido</th><th class="num">Lançamentos</th>',
            r.producaoPorItem.map(p => `<tr><td>${esc(p.codigo)}</td><td>${esc(p.nome)}</td><td class="num">${fmtN(p.quantidade)}</td><td class="num">${p.lancamentos}</td></tr>`).join(''),
            `<tr><td colspan="2">TOTAL</td><td class="num">${fmtN(soma(r.producaoPorItem, p => p.quantidade))}</td><td class="num">${fmtN(soma(r.producaoPorItem, p => p.lancamentos))}</td></tr>`)
            : '<div class="vazio">Sem produção no período.</div>'}
        <h3 style="margin-top:18px">Consumo por insumo</h3>
        ${r.consumoPorInsumo.length ? tabela('<th>Código</th><th>Insumo</th><th class="num">Consumido</th><th class="num">Saldo atual</th>',
            r.consumoPorInsumo.map(c => `<tr><td>${esc(c.codigo)}</td><td>${esc(c.nome)}</td><td class="num">${fmtN(c.quantidade)}</td><td class="num ${c.saldoAtual < 0 ? 'neg' : ''}">${fmtN(c.saldoAtual)}</td></tr>`).join(''),
            `<tr><td colspan="2">TOTAL</td><td class="num">${fmtN(soma(r.consumoPorInsumo, c => c.quantidade))}</td><td></td></tr>`)
            : '<div class="vazio">Sem consumo no período.</div>'}
        <h3 style="margin-top:18px">Cálculo: insumos gastos por item criado</h3>
        ${r.calculoPorItem.length ? tabela('<th>Item criado</th><th class="num">Produzido</th><th>Insumo</th><th class="num">Consumido</th><th class="num">Por unidade</th>',
            r.calculoPorItem.map(c => `<tr><td>${esc(c.itemNome)}</td><td class="num">${fmtN(c.itemProduzido)}</td><td>${esc(c.insumoNome)}</td><td class="num">${fmtN(c.insumoConsumido)}</td><td class="num">${fmtDec(c.insumoConsumido / c.itemProduzido)}</td></tr>`).join(''))
            : '<div class="vazio">Sem dados.</div>'}
        <h3 style="margin-top:18px">Fechamento por dia</h3>
        ${r.porDia.length ? tabela('<th>Data</th><th class="num">Lançamentos</th><th class="num">Itens produzidos</th><th class="num">Insumos consumidos</th>',
            r.porDia.map(d => `<tr><td>${fmtData(d.data + 'T12:00:00')}</td><td class="num">${d.lancamentos}</td><td class="num">${fmtN(d.itensProduzidos)}</td><td class="num">${fmtN(d.insumosConsumidos)}</td></tr>`).join(''))
            : '<div class="vazio">Sem dias com produção.</div>'}`;
}

// ------------------------------------------------------------ BACKUP
async function carregarBackupStatus() {
    try {
        const s = await api('/api/backup/status');
        const modoWeb = s.modo === 'web';
        $('#backup-controles-web')?.classList.toggle('oculto', !modoWeb);
        $('#lnk-versao-desktop')?.classList.toggle('oculto', !modoWeb);
        if (modoWeb) {
            $('#backup-ajuda').innerHTML = 'Seus dados ficam gravados no armazenamento persistente do navegador (<b>IndexedDB</b>). '
                + 'Para não perder nada mesmo se apagar todo o histórico do navegador, clique em <b>Vincular pasta no HD</b> (Chrome/Edge) '
                + 'ou baixe uma cópia <code>.json</code>.';
            $('#btn-vincular-hd').classList.toggle('oculto', !s.hdDisponivel);
            $('#btn-reautorizar-hd').classList.toggle('oculto', !(s.hdVinculado && s.hdPermissao !== 'granted'));
            $('#btn-desvincular-hd').classList.toggle('oculto', !s.hdVinculado);
            $('#cfg-saldo-negativo').checked = estado.sistema.permitirSaldoNegativo;
        }
        $('#backup-status').className = '';
        $('#backup-status').innerHTML = `
            <div class="calc-linha"><span>Destino</span><b>${esc(s.pasta)}</b></div>
            <div class="calc-linha"><span>Backup automático</span><b>${modoWeb ? (s.hdVinculado ? (s.hdPermissao === 'granted' ? 'Ligado no HD' : 'Aguardando reautorização no HD') : 'IndexedDB (vincule pasta p/ auto-save no HD)') : (s.habilitado ? 'Ligado' : 'Desligado')}</b></div>
            <div class="calc-linha"><span>Dados salvos</span><b>${s.existeBackup ? 'Sim' : 'Ainda não'}</b></div>
            <div class="calc-linha"><span>Último backup nesta sessão</span><b>${s.ultimoBackupNestaSessao ? fmtDataHora(s.ultimoBackupNestaSessao) : '—'}</b></div>
            ${s.ultimoErro ? `<div class="erro-box">Aviso: ${esc(s.ultimoErro)}</div>` : ''}`;
    } catch (e) { toast(e.message, 'erro'); }
}

async function carregarBackupPill() {
    const pill = $('#pill-backup');
    try {
        const s = await api('/api/backup/status');
        if (s.ultimoErro) { pill.className = 'pill erro'; pill.textContent = '⚠ erro no backup'; }
        else if (s.modo === 'web') {
            if (s.hdVinculado && s.hdPermissao === 'granted') { pill.className = 'pill ok'; pill.textContent = '💾 HD + navegador ok'; }
            else if (s.hdVinculado) { pill.className = 'pill aviso'; pill.textContent = '🔓 reautorizar HD'; }
            else { pill.className = s.existeBackup ? 'pill ok' : 'pill'; pill.textContent = '🌐 salvo no navegador'; }
        }
        else if (s.existeBackup) { pill.className = 'pill ok'; pill.textContent = '💾 backup no HD ok'; }
        else { pill.className = 'pill'; pill.textContent = '💾 sem backup ainda'; }
    } catch { pill.className = 'pill erro'; pill.textContent = 'servidor offline'; }
}

// ------------------------------------------------------------ eventos
function ligarEventos() {
    $$('.aba').forEach(b => b.addEventListener('click', () => mostrarAba(b.dataset.aba)));

    // lançar
    $('#form-producao').addEventListener('submit', registrarProducao);
    $('#p-item').addEventListener('change', () => { aplicarReceita(); salvarRascunho(); });
    $('#p-qtd').addEventListener('input', () => {
        if (estado.autoReceita) {
            const item = produtoPorId($('#p-item').value);
            const qtd = parseInt($('#p-qtd').value, 10) || 1;
            if (item && item.receita.length) {
                const linhas = $$('#p-insumos .linha-insumo');
                item.receita.forEach((r, i) => { if (linhas[i]) $('.ins-qtd', linhas[i]).value = r.quantidadePorUnidade * qtd; });
            }
        }
        atualizarCalculo(); salvarRascunho();
    });
    ['#p-operador', '#p-obs', '#p-estoque'].forEach(s => $(s).addEventListener('input', () => { atualizarCalculo(); salvarRascunho(); }));
    $('#btn-add-insumo').addEventListener('click', () => { adicionarLinha($('#p-insumos'), {}, mudouLinha); mudouLinha(true); });
    $('#btn-receita').addEventListener('click', aplicarReceita);
    $('#btn-limpar').addEventListener('click', () => limparFormulario(false));
    $('#btn-atualizar-hoje').addEventListener('click', carregarHoje);
    $('#btn-inicio-insumo')?.addEventListener('click', () => abrirProduto(null, 'INSUMO'));
    $('#btn-inicio-item')?.addEventListener('click', () => abrirProduto(null, 'ITEM_CRIADO'));
    document.body.addEventListener('click', ev => {
        const b = ev.target.closest('[data-estornar]');
        if (b) abrirEstorno(Number(b.dataset.estornar));
        const f = ev.target.closest('[data-fechar]');
        if (f) f.closest('dialog').close();
    });
    $('#form-estorno').addEventListener('submit', async ev => {
        ev.preventDefault();
        await acao(null, async () => {
            await api(`/api/producoes/${estado.estorno}/estorno`, {json: {motivo: $('#x-motivo').value.trim()}});
            $('#dlg-estorno').close();
            toast('Lançamento estornado.', 'ok');
            await carregarProdutos();
            carregarHoje(); carregarHistorico(); carregarBackupPill();
        });
    });

    // estoque
    $('#btn-novo-produto').addEventListener('click', () => abrirProduto());
    $('#e-busca').addEventListener('input', debounce(carregarEstoque, 250));
    $('#e-tipo').addEventListener('change', carregarEstoque);
    $('#e-inativos').addEventListener('change', carregarEstoque);
    $('#tb-estoque').addEventListener('click', async ev => {
        const mov = ev.target.closest('[data-mov]');
        if (mov) return abrirMovimento(mov.dataset.mov, mov.dataset.id).catch(e => toast(e.message, 'erro'));
        const ed = ev.target.closest('[data-editar]');
        if (ed) return abrirProduto(await api(`/api/produtos/${ed.dataset.editar}`).catch(e => { toast(e.message, 'erro'); return null; }));
        const at = ev.target.closest('[data-ativo]');
        if (at) {
            await acao(at, async () => {
                await api(`/api/produtos/${at.dataset.id}/ativo?valor=${at.dataset.ativo}`, {method: 'PATCH'});
                await carregarProdutos(); carregarEstoque();
            });
        }
    });
    $('#form-mov').addEventListener('submit', async ev => {
        ev.preventDefault();
        const {tipo, produto} = estado.movimento;
        await acao(null, async () => {
            await api('/api/movimentacoes', {json: {produtoId: produto.id, tipo, quantidade: parseInt($('#m-qtd').value, 10), observacao: $('#m-obs').value.trim() || null}});
            $('#dlg-mov').close();
            toast('Movimentação registrada.', 'ok');
            await carregarProdutos(); carregarEstoque(); carregarBackupPill();
        });
    });
    $('#form-produto').addEventListener('submit', salvarProduto);
    $('#f-tipo').addEventListener('change', alternarReceita);
    $('#f-add-receita').addEventListener('click', () => adicionarLinha($('#f-receita'), {}));

    // histórico
    $('#h-inicio').value = $('#h-fim').value = hojeISO();
    $('#btn-historico').addEventListener('click', carregarHistorico);
    $('#h-visao').addEventListener('change', carregarHistorico);

    // relatórios
    atalhoPeriodo('hoje');
    $$('[data-atalho]').forEach(b => b.addEventListener('click', () => atalhoPeriodo(b.dataset.atalho)));
    $('#btn-relatorio').addEventListener('click', ev => acao(ev.currentTarget, verRelatorio));
    $('#btn-excel').addEventListener('click', ev => acao(ev.currentTarget, () => {
        const {ini, fim} = periodoRelatorio();
        return baixar(`/api/relatorios/excel?inicio=${ini}&fim=${fim}`, `kavika-relatorio-${ini}.xlsx`);
    }));
    $('#pill-backup').addEventListener('click', () => mostrarAba('relatorios'));
    $('#btn-backup-agora').addEventListener('click', ev => acao(ev.currentTarget, async () => {
        const r = await api('/api/backup/agora', {method: 'POST'});
        toast(`Backup gravado em ${r.arquivoJson}`, 'ok');
        carregarBackupStatus(); carregarBackupPill();
    }));
    $('#btn-snapshot').addEventListener('click', ev => acao(ev.currentTarget, () =>
        baixar('/api/backup/snapshot', `kavika-backup-${hojeISO()}.json`)));
    $('#btn-exportar-sql')?.addEventListener('click', ev => acao(ev.currentTarget, () =>
        baixar('/api/backup/sql', `kavika-mysql-${hojeISO()}.sql`)));
    $('#btn-vincular-hd')?.addEventListener('click', ev => acao(ev.currentTarget, async () => {
        const r = await api('/api/backup/vincular-hd', {method: 'POST'});
        if (r.restaurado) {
            toast(`Pasta vinculada e restaurados ${r.restaurado.produtos} produtos do backup encontrado no HD.`, 'ok');
            await iniciarDados();
        } else {
            toast(`Pasta no HD vinculada: ${r.arquivoJson}`, 'ok');
        }
        carregarBackupStatus(); carregarBackupPill();
    }));
    $('#btn-reautorizar-hd')?.addEventListener('click', ev => acao(ev.currentTarget, async () => {
        const r = await api('/api/backup/reautorizar-hd', {method: 'POST'});
        toast(`Pasta reautorizada e backup salvo em ${r.arquivoJson}`, 'ok');
        carregarBackupStatus(); carregarBackupPill();
    }));
    $('#btn-desvincular-hd')?.addEventListener('click', ev => acao(ev.currentTarget, async () => {
        await api('/api/backup/desvincular-hd', {method: 'POST'});
        toast('Pasta do HD desvinculada.', 'ok');
        carregarBackupStatus(); carregarBackupPill();
    }));
    $('#cfg-saldo-negativo')?.addEventListener('change', async ev => {
        const val = ev.currentTarget.checked;
        await api('/api/sistema/config', {json: {permitirSaldoNegativo: val}});
        estado.sistema.permitirSaldoNegativo = val;
        atualizarCalculo();
        toast(val ? 'Saldo negativo permitido.' : 'Bloqueio de saldo negativo ativado.', 'ok');
    });
    $('#arq-restaurar').addEventListener('change', async ev => {
        const arq = ev.target.files[0];
        ev.target.value = '';
        if (!arq) return;
        const aviso = estado.sistema.modo === 'web'
            ? 'Isso substituirá os dados salvos neste navegador.'
            : 'Só funciona com o banco vazio.';
        if (!confirm(`Restaurar os dados do arquivo "${arq.name}"?\n${aviso}`)) return;
        await acao(null, async () => {
            const fd = new FormData();
            fd.append('arquivo', arq);
            const r = await api('/api/backup/restaurar', {method: 'POST', body: fd});
            toast(`Restaurado: ${r.produtos} produtos, ${r.lancamentos} lançamentos, ${r.movimentacoes} movimentações.`, 'ok');
            await iniciarDados();
        });
    });
}

async function iniciarDados() {
    estado.sistema = await api('/api/sistema/info').catch(() => estado.sistema);
    await carregarProdutos();
    restaurarRascunho();
    carregarHoje();
    carregarBackupPill();
}

document.addEventListener('DOMContentLoaded', async () => {
    carregarOperadores();
    ligarEventos();
    try {
        await iniciarDados();
    } catch (e) {
        toast(e.message, 'erro');
    }
    mostrarAba(localStorage.getItem('kavika.aba') || 'lancar');
    setInterval(carregarBackupPill, 30000);
});
