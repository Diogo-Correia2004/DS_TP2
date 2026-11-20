-- Schema da Base de Dados do Serviço Operacional
-- Localização: src/servico_operacional/data/operacional.db

CREATE TABLE IF NOT EXISTS eventos_processados (
    evento_id TEXT PRIMARY KEY,
    tipo_evento TEXT NOT NULL,
    processado_em TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS membros (
    casa_id TEXT PRIMARY KEY,
    telhado_id TEXT,
    rua_id TEXT NOT NULL,
    nome_membro TEXT NOT NULL,
    contacto TEXT
);

CREATE TABLE IF NOT EXISTS periodos (
    periodo_id TEXT PRIMARY KEY,
    estado TEXT NOT NULL CHECK (estado IN ('ABERTO', 'FECHADO')),
    fechado_em TEXT
);

CREATE TABLE IF NOT EXISTS medicoes_consumo (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    evento_id TEXT UNIQUE NOT NULL,
    casa_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    valor_kw REAL NOT NULL,
    atrasada INTEGER NOT NULL DEFAULT 0,
    recebida_em TEXT NOT NULL,
    UNIQUE (casa_id, periodo_id, atrasada)
);

CREATE TABLE IF NOT EXISTS medicoes_producao (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    evento_id TEXT UNIQUE NOT NULL,
    telhado_id TEXT NOT NULL,
    rua_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    valor_kw REAL NOT NULL,
    atrasada INTEGER NOT NULL DEFAULT 0,
    recebida_em TEXT NOT NULL,
    UNIQUE (telhado_id, periodo_id, atrasada)
);

CREATE TABLE IF NOT EXISTS saldos_periodo (
    periodo_id TEXT PRIMARY KEY,
    producao_total_kw REAL NOT NULL,
    consumo_total_kw REAL NOT NULL,
    saldo_kw REAL NOT NULL,
    tem_excedente INTEGER NOT NULL,
    calculado_em TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS estado_painel (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    excedente_ativo INTEGER NOT NULL DEFAULT 0,
    ultimo_periodo_id TEXT,
    atualizado_em TEXT NOT NULL
);

-- Inicializa a linha única do estado do painel se não existir
INSERT OR IGNORE INTO estado_painel (id, excedente_ativo, ultimo_periodo_id, atualizado_em)
VALUES (1, 0, NULL, datetime('now'));

CREATE TABLE IF NOT EXISTS pedidos_intervencao (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    telhado_id TEXT NOT NULL,
    casa_id TEXT,
    periodo_id TEXT NOT NULL,
    causa TEXT NOT NULL CHECK (causa IN ('sujidade', 'avaria')),
    tipo_acao TEXT NOT NULL CHECK (tipo_acao IN ('NOTIFICACAO_LIMPEZA_MEMBRO', 'INTERVENCAO_GESTOR')),
    justificacao TEXT NOT NULL,
    estado TEXT NOT NULL DEFAULT 'ABERTO' CHECK (estado IN ('ABERTO', 'RESOLVIDO')),
    criado_em TEXT NOT NULL
);
