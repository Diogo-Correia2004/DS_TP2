-- Schema da Base de Dados do Serviço de Triagem
-- Localização: src/servico_triagem/data/triagem.db

CREATE TABLE IF NOT EXISTS eventos_processados (
    evento_id TEXT PRIMARY KEY,
    tipo_evento TEXT NOT NULL,
    processado_em TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS vista_producao_telhados (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    evento_id TEXT UNIQUE NOT NULL,
    telhado_id TEXT NOT NULL,
    rua_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    valor_kw REAL NOT NULL,
    registado_em TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS vista_relatos_membros (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    evento_id TEXT UNIQUE NOT NULL,
    telhado_id TEXT NOT NULL,
    casa_id TEXT NOT NULL,
    texto_relato TEXT NOT NULL,
    timestamp_relato TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS auditoria_triagem (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    telhado_id TEXT NOT NULL,
    rua_id TEXT NOT NULL,
    periodo_id TEXT NOT NULL,
    contexto_enviado_json TEXT NOT NULL,
    resposta_bruta_llm TEXT,
    origem_decisao TEXT NOT NULL CHECK (origem_decisao IN ('IA', 'FALLBACK_KEYWORDS', 'FALLBACK_OMISSAO')),
    motivo_fallback TEXT,
    causa_final TEXT NOT NULL CHECK (causa_final IN ('sombra', 'sujidade', 'avaria')),
    justificacao_final TEXT NOT NULL,
    registado_em TEXT NOT NULL
);
