# O que é MCP
**MCP (Model Context Protocol)** é o **protocolo** que define como um “cliente” (ChatGPT, Claude, Copilot…) conversa com um “servidor” (o seu app).  
Ele padroniza:
- **handshake** (`initialize` + negociação de versão),
- **ações** (*tools* como `getWeatherForecastByLocation`, `search`, `fetch`),
- **recursos** (files/urls), **prompts**, **eventos**,
- **formato de mensagens** (JSON-RPC).

➡️ MCP é a “**língua**” e as “**regras gramaticais**”.

# O que é SSE (no contexto MCP)
**SSE (Server-Sent Events)** é um **jeito de transportar** as mensagens do MCP por HTTP.  
Com SSE, normalmente existem **dois endpoints**:
- `GET /sse` → abre um **stream contínuo** onde o **servidor envia eventos** para o cliente (texto `text/event-stream`).
- `POST /mcp/message` → o **cliente envia** comandos JSON-RPC (p.ex. `tools/list`, `tools/call`).

Características:
- Usa **duas conexões** (uma para receber eventos, outra para enviar comandos).
- Funciona bem localmente (Claude Desktop, Copilot/VS Code).
- É o modo “clássico/legado” em muitos servidores MCP Java 1.0.x.

➡️ SSE é o **“fio do telefone”** antigo: um canal para ouvir, outro para falar.

# O que é Streamable HTTP (no contexto MCP)
**Streamable HTTP** é o **transporte mais novo** do MCP que simplifica a topologia:
- **Um único endpoint** (ex.: `/mcp`).
- **GET `/mcp`** → abre o stream de eventos (como SSE).
- **POST `/mcp`** → envia mensagens JSON-RPC (como antes).
- Melhor convivência com **proxies, balanceadores e HTTPS público**, e pensado para **nuvem**.

Características:
- **Uma URL só**, reduz a chance de erro de rota/porta.
- Normalmente oferece **keep-alive/heartbeats** e negociação de versão moderna do MCP.
- Recomendado para integração com **ChatGPT (MCP)** e outros hosts que já miram as versões mais novas do protocolo.

➡️ Streamable é o “**telefone moderno**”: um **único número** para falar e ouvir, mais amigável para internet pública.

---

## Diferenças práticas (resumo)

| Tema | SSE (HTTP + SSE) | Streamable HTTP |
|---|---|---|
| Endpoints | 2 (ex.: `GET /sse` e `POST /mcp/message`) | 1 (ex.: `GET/POST /mcp`) |
| Conexões | Uma p/ eventos + uma p/ POST | Uma URL única (abre stream + faz POST) |
| Simplicidade de rede | Boa localmente | Melhor p/ nuvem/proxy/HTTPS |
| Compatibilidade | Padrão em stacks mais antigas (ex.: Spring AI 1.0.x) | Preferido em stacks novas (ex.: Spring AI 1.1.x) |
| Uso típico | Claude/VS Code local | ChatGPT MCP e produção pública |

---

## Quando usar qual?

- **Estou desenvolvendo local e usando Claude Desktop/VS Code** → **SSE** já resolve.
- **Quero conectar no ChatGPT MCP (HTTPS público)** ou rodar atrás de proxy/CDN → **Streamable HTTP** é a melhor escolha.
- **Quero compatibilidade máxima** → implemente **Streamable**; mantenha SSE se você precisa falar com clientes mais antigos.

---

## Como fica na sua app (Spring AI, visão rápida)

- **SSE (Spring AI 1.0.x + WebMVC):**
    - Endpoints padrão: `GET /sse` e `POST /mcp/message`.
    - Não use `web-application-type: none`.
    - Bom para local.

- **Streamable HTTP (Spring AI 1.1.x+):**
    - Endpoint único (ex.: `/mcp`).
    - Ideal para publicar em **HTTPS** e integrar ao **ChatGPT**.
    - Você continua expondo as mesmas *tools* (`search`, `fetch`, etc.).

