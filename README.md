# RecoveryLoop API

API Java Spring Boot do RecoveryLoop, um sistema de acompanhamento de recuperacao de saude usando dados do Apple Health/Apple Watch, check-ins manuais, analise por IA com OpenClaw e relatorios via Telegram.

## Stack

- Java 21
- Spring Boot
- Maven
- PostgreSQL
- Flyway
- Spring Data JPA
- Spring Web
- Validation
- Actuator
- Docker Compose

## Rodando localmente

Suba o PostgreSQL:

```bash
docker compose up -d postgres
```

Rode a API:

```bash
./mvnw spring-boot:run
```

Verifique a saude da aplicacao:

```bash
curl http://localhost:8080/actuator/health
```

Verifique o endpoint de ping:

```bash
curl http://localhost:8080/api/v1/ping
```

## Configuracao

Perfil local padrao:

- Banco: `jdbc:postgresql://localhost:5432/recoveryloop`
- Usuario: `recoveryloop`
- Senha: `recoveryloop`
- API Key de ingestao: `local-dev-api-key`

Variaveis esperadas em producao:

- `SPRING_PROFILES_ACTIVE=prod`
- `DATABASE_URL`
- `DATABASE_USERNAME`
- `DATABASE_PASSWORD`
- `RECOVERYLOOP_INGESTION_API_KEY`
- `PORT` opcional, padrao `8080`

Endpoints de ingestao devem enviar a API Key no header:

```http
X-RecoveryLoop-Api-Key: local-dev-api-key
```

## Teste fim a fim

Suba a API apontando para o banco local, OpenClaw e Telegram:

```bash
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5433/recoveryloop \
OPENCLAW_BASE_URL=https://seu-openclaw-server \
OPENCLAW_API_KEY=sua_openclaw_key \
TELEGRAM_ENABLED=true \
TELEGRAM_BOT_TOKEN=seu_bot_token \
TELEGRAM_DEFAULT_CHAT_ID=seu_chat_id \
./mvnw spring-boot:run
```

Configure o Health Auto Export no iOS para enviar `POST` para:

```text
https://seu-dominio-recoveryloop/api/v1/ingest/health-auto-export
```

Com headers:

```http
Content-Type: application/json
X-RecoveryLoop-Api-Key: local-dev-api-key
```

Depois crie ou atualize o check-in do dia:

```bash
curl -X POST http://localhost:8080/api/v1/checkins/daily \
  -H "Content-Type: application/json" \
  -d '{"checkinDate":"2026-05-10","painLevel":3,"fatigueLevel":4,"bowelStatus":"normal","urineNightEvents":1,"paresthesiaLevel":2,"mood":"ok","notes":"Teste fim a fim"}'
```

Gere o relatório:

```bash
curl -X POST http://localhost:8080/api/v1/reports/generate/today
```

O relatório inclui um resumo consolidado dos batches brutos, chama OpenClaw sem enviar o payload completo e tenta enviar a mensagem por Telegram.
