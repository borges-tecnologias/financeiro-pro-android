# Financeiro Pro — Android

App nativo (Kotlin + Jetpack Compose + Material 3) do **Financeiro Pro**, **offline-first**, com
sincronização bidirecional com o portal web (`api/mobile.php`).

> Requer um servidor com o **Financeiro Pro 2.0+** instalado (versão pública do sistema web).
> A API usada pelo app está documentada em `docs/API.md` do repositório do sistema web.

## Recursos
- Início com KPIs do mês (toque em um indicador para abrir as faturas filtradas), Faturas, Cartões, Fluxo e Mais.
- Funciona sem internet: tudo fica no banco local e sincroniza quando houver rede.
- Anexos (foto/PDF) enviados pelo celular e todos os do servidor disponíveis offline.
- Exportar **PDF e Excel** em Início, Faturas e Cartões, com o mesmo motor e visual do portal.
- Login com usuário e senha do portal, com suporte a 2FA (Google Authenticator).
- Aviso diário de vencimentos.

## Compilar
Requisitos: Android Studio recente, **JDK 21** e Android SDK 35.

1. Android Studio → *Open* → esta pasta (ou `./gradlew assembleDebug` no terminal).
2. *(Opcional)* Endereço padrão do servidor, para não precisar digitá-lo no login — em
   `~/.gradle/gradle.properties`:
   ```properties
   financeiro.server=https://seu-dominio.com.br
   ```
   Sem isso o app pede o endereço na tela de login.
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`

O *release* vem assinado com a chave de **debug** para instalar direto. Para distribuir, crie sua keystore
e troque o `signingConfig` em `app/build.gradle.kts` (nunca publique a keystore nem senhas).

## Como funciona a sincronização
- Todo dado fica no banco local (Room). As telas leem só do aparelho.
- Alterações locais entram numa fila (`outbox`) e sobem sozinhas quando há rede
  (WorkManager: logo após editar, ao abrir o app e a cada 30 min).
- Do servidor vêm só as mudanças desde o último cursor (`updated_at_sync`) e as exclusões (`sync_tombstones`).
- Conflito: vence a última edição (relógio do servidor). Exclusão no portal vence edição offline mais antiga.
- **Mais → Forçar sync**: baixa tudo de novo (use após restaurar um backup no portal).

## Estrutura
| Pasta | Conteúdo |
|---|---|
| `data/` | Room (registros genéricos + fila), DataStore da sessão, modelos, repositório |
| `sync/` | Cliente HTTP, motor de sincronização, WorkManager e aviso de vencimentos |
| `domain/Finance.kt` | Regras de negócio (mesmo cálculo da Análise do portal) |
| `export/` + `assets/export/` | Exportação PDF/Excel (jsPDF, AutoTable, ExcelJS em WebView oculto) |
| `ui/` | Tema, componentes, formulários e telas |

## Teste de paridade da Análise
`AnalyticsParityTest` compara o cálculo offline com `get_analytics_data` do servidor usando dados exportados
fora do projeto. Variáveis: `FIN_FIXTURE`, `FIN_SERVER`, `FIN_MONTH` e `FIN_DEBTORS` (ex.: `Ana,Bia,Familia`).
Sem elas o teste é ignorado.

## Bibliotecas de terceiros
jsPDF, jsPDF-AutoTable e ExcelJS (MIT), incluídas em `app/src/main/assets/export/`.
