create table report_prompt_templates (
    id uuid primary key default gen_random_uuid(),
    template_key varchar(120) not null,
    description varchar(240),
    template_text text not null,
    enabled boolean not null default true,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    constraint uk_report_prompt_templates_key unique (template_key)
);

insert into report_prompt_templates (template_key, description, template_text, enabled)
values (
    'daily_report_openclaw',
    'Prompt principal para gerar o relatório diário enviado ao OpenClaw',
    $prompt$
PERFIL:
- Nome: Diego
- Contexto clínico: acompanhamento de recuperação funcional e bem-estar
- Estilo: {{reportStyle}}
- Tom: {{tone}}
- Tamanho máximo: {{maxLength}}

ESCOPO:
- Data analisada: {{reportDate}}
- Data do upload: {{uploadDate}}
- Timezone: {{timezone}}
- O relatório deve falar da data analisada, não do dia do upload.

DADOS EXTRAÍDOS DO RELÓGIO:
{{watchData}}

COMPARAÇÃO RECENTE:
{{comparison}}

QUALIDADE DOS DADOS:
{{quality}}

REGRAS OBRIGATÓRIAS DE SEGURANÇA E QUALIDADE:
- Não inventar dados ausentes.
- Não afirmar que algo está bom, estável ou adequado quando a métrica estiver marcada como suspeita, baixa confiabilidade ou indisponível.
- Não fazer diagnóstico médico.
- Não recomendar aumento de esforço físico com dados suspeitos.
- Para passos e energia ativa, use o total diário, não a média por amostra.
- Para frequência cardíaca e HRV, use média/min/max conforme disponível.
- Quando houver poucos dias válidos na comparação, diga que a tendência tem baixa robustez.
- Se passos estiverem suspeitos, diga que não foram usados para conclusão.

TAREFA:
Gere um relatório curto, em português, com no máximo 6 blocos:
1. Resumo rápido
2. Dados do relógio (crie um pequena tabela)
3. Sono e recuperação
4. Atividade e carga
5. Pontos de atenção
6. Recomendações para hoje
$prompt$,
    true
);
