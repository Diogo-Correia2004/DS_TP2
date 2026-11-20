-- Schema da Base de Dados Local do Serviço Operacional (SQLite)
-- Em conformidade com o documento ARCHITECTURE.md do Bairro Solar

-- 1. Controlo de Idempotência (eventos já processados pelos consumidores)
CREATE TABLE IF NOT EXISTS eventos_processados (
    evento_id TEXT PRIMARY KEY,
    tipo_evento TEXT NOT NULL,
    processado_em TEXT NOT NULL
);

-- 2. Controlo de Períodos (aberto vs fechado após periodo.encerrado)
CREATE TABLE IF NOT EXISTS periodos (
    periodo_id TEXT PRIMARY KEY,
    estado TEXT NOT NULL CHECK (estado IN ('ABERTO', 'FECHADO')),
    fechado_em TEXT
);

-- 3. Medições de Produção (1 medição válida por telhado e período)
CREATE TABLE IF NOT EXISTS medicoes_producao (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    evento_id TEXT UNIQUE NOT NULL,
    telhado_id TEXT NOT NULL,
    rua_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    valor_kw REAL NOT NULL,
    atrasada INTEGER NOT NULL DEFAULT 0, -- 0 = válida no cálculo/deteção, 1 = chegou após periodo.encerrado
    recebida_em TEXT NOT NULL,
    UNIQUE (telhado_id, periodo_id, atrasada)
);

-- 4. Anomalias de Produção Detetadas (para auditoria local e rastreabilidade)
CREATE TABLE IF NOT EXISTS anomalias_detetadas (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    telhado_id TEXT NOT NULL,
    rua_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    producao_telhado_kw REAL NOT NULL,
    media_vizinhos_kw REAL NOT NULL,
    detetada_em TEXT NOT NULL,
    UNIQUE (telhado_id, periodo_id)
);
