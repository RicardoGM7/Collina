# Collina — Sistema de Gestão de Clube Poliesportivo

Aplicação web integrada para gestão operacional, administrativa, financeira, de associados, reservas de espaços, estoque/pedidos, escalas/RH e atendimento assistido por inteligência artificial de um clube poliesportivo.

> **Projeto Acadêmico — Engenharia de Software**  
> **Instituição:** Universidade Federal de Sergipe (UFS) — Departamento de Computação (DCOMP)  
> **Arquitetura:** Monólito Modular em Camadas (Spring Boot 4 + React 18 + PostgreSQL 16)  
> **Aplicação em produção:** https://collina-web.onrender.com

---

## Sumário

- [Módulos e Funcionalidades](#módulos-e-funcionalidades)
- [Perfis de Acesso (RBAC)](#perfis-de-acesso-rbac)
- [Tecnologias Utilizadas](#tecnologias-utilizadas)
- [Arquitetura e Estrutura do Projeto](#arquitetura-e-estrutura-do-projeto)
- [Autenticação e Variáveis de Ambiente](#autenticação-e-variáveis-de-ambiente)
- [Como Executar Localmente](#como-executar-localmente)
- [Testes Automatizados](#testes-automatizados)
- [Deploy](#deploy)
- [Documentação e Coleções HTTP](#documentação-e-coleções-http)
- [Equipe](#equipe)

---

## Módulos e Funcionalidades

### 1. Autenticação e Gestão de Usuários (`auth`)
- Autenticação via **Firebase Auth** (JWT Bearer Token) validada a cada requisição pelo `FirebaseAuthenticationFilter`.
- Tabela `tb_usuario` no PostgreSQL como fonte única de verdade para perfil (RBAC) e status (`ATIVO`/`INATIVO`), com sincronização automática de contas e bloqueio imediato de usuários inativos.
- Painel administrativo para criação de contas, alteração de perfil e ativação/desativação de acesso.

### 2. Associados, Dependentes e Planos (`associados`)
- Cadastro e consulta de associados titulares (categorias `CONTRIBUINTE` e `PROPRIETARIO`), busca por ID/CPF/situação, autocadastro (`/associados/me`) e controle de situação cadastral (`ATIVO`, `SUSPENSO`, `INATIVO`) com efeito em cascata nos vínculos e na conta de acesso.
- Gestão de dependentes respeitando cota do plano e elegibilidade etária (**limite de 21 anos**, com rotina agendada em `InativacaoDependenteAgendador`).
- Configuração de planos (`BASICO`, `PLUS`, `PREMIUM`, `PROPRIETARIO`) com mensalidade, limite mensal de reservas e máximo de dependentes ativos.

### 3. Espaços Físicos e Reservas (`espacos`)
- Cadastro de espaços físicos (públicos ou controlados por capacidade/AVCB, limite de convidados e uso exclusivo para treino) e alteração de estado operacional (`ATIVO`, `EM_MANUTENCAO`, `INATIVO`).
- Grade indivisível de **blocos de 2 horas** (`LIVRE`, `TREINO`, `MANUTENCAO`) com validação de sobreposição.
- Solicitação de reservas pelo titular com checagem de antecedência máxima, adimplência financeira, cota mensal do plano, capacidade máxima, trava pessimista e índice único no banco contra conflitos simultâneos.
- Cancelamento de reservas (até o dia anterior à data agendada) e consulta de disponibilidade/agenda.

### 4. Financeiro e Mensalidades (`financeiro`)
- Controle de saldo do clube, fluxo de caixa (entradas, saídas, cancelamentos com motivo) e relatório de fechamento mensal por competência (`YYYY-MM`).
- Gestão de mensalidades (abertura, fechamento mensal, cancelamento e reemissão), lançamento de gastos avulsos, relatório de inadimplentes e fila de solicitações de gasto por prioridade.
- Pagamentos manuais e fluxo de cobrança via gateway/webhook (com simulador stub configurável para testes).
- Integração com o módulo de Pedidos para registro financeiro automático de vendas confirmadas.

### 5. Estoque, Cardápio e Pedidos (`estoque`)
- Gestão de produtos, categorias (com cores personalizadas), saldos, alertas de estoque baixo e cálculo de valor total em inventário.
- Movimentações manuais (`COMPRA_FORNECEDOR`, `USO_INTERNO`, `PERDA_DANO`) e baixas automáticas por `VENDA`, registrando o **usuário responsável** em cada movimentação para auditoria.
- Fluxo completo de pedidos (balcão e portal do associado): criação vinculada ao usuário, edição de itens, validação de saldo, confirmação de pagamento com baixa atômica no estoque, entrega e cancelamento.

### 6. Funcionários, Contratos, Escalas e RH (`funcionarios`)
- API REST completa e testada no back-end para cadastro de funcionários, gestão de relações contratuais e rescisões, turnos, escalas, validação e controle de alocações, registro de presenças/ausências, férias, afastamentos e relatórios/ranking de presença.

### 7. Carollina AI — Assistente Inteligente (`chat`)
- Assistente integrada via **Spring AI 2.0.2 + Google Gemini (`gemini-flash-lite-latest`)** com **streaming em tempo real (SSE)** no painel lateral.
- **Execução autônoma de ferramentas (`@Tool`)** cobrindo Estoque/Cardápio/Pedidos, Financeiro, Espaços/Reservas e Cadastros.
- **Human-in-the-Loop obrigatório:** nenhuma ferramenta grava no banco diretamente — toda escrita gera um **card de confirmação interativo** no front-end (com proteção contra clique duplo, expiração de 10 minutos e atualização automática da tela aberta após confirmar).
- **Segurança por design:** módulos **Financeiro** e **Cadastros** são estritamente **somente leitura** na IA; roteamento determinístico por módulo reduz latência e tokens; locks por conversa evitam condições de corrida na `ChatMemory`.

---

## Perfis de Acesso (RBAC)

| Perfil (`tb_usuario`) | Role Spring Security | Módulos Web | Acesso à Carollina AI |
| :--- | :--- | :--- | :--- |
| **Administrador** | `ROLE_ADMIN` | Todos os módulos e gestão de usuários | Completo (Cadastros, Espaços/Reservas, Financeiro, Estoque/Pedidos) |
| **Recepção** | `ROLE_RECEPCAO` | Cadastros, Mensalidades (atendimento), Espaços e Reservas | Cadastros *(leitura)* e Espaços/Reservas *(blocos e contas de usuário restritos a ADMIN)* |
| **Financeiro** | `ROLE_FINANCEIRO` | Financeiro, Inadimplentes, Processamento e Mensalidades | Financeiro *(somente leitura)* |
| **Estoque** | `ROLE_ESTOQUE` | Estoque e Pedidos | Estoque, Cardápio e Pedidos *(com confirmação em card)* |
| **Escala / RH** | `ROLE_ESCALA_RH` | Escalas, Turnos, Funcionários e RH | Sem acesso |
| **Associado** | `ROLE_ASSOCIADO` | Portal do Associado (dados, mensalidades, reservas, pedidos) | Sem acesso |

---

## Tecnologias Utilizadas

- **Back-end:** Java 21, Spring Boot `4.1.1`, Spring Data JPA (Hibernate), Spring Security, Bean Validation, Spring AI `2.0.2` (Google GenAI), Firebase Admin SDK `9.7.0`, Lombok, Maven Wrapper.
- **Front-end:** React `18.3`, TypeScript `5.6`, Vite `5.4`, React Router DOM `6`, Axios, Firebase Web SDK `10`, Lucide React, React Hot Toast.
- **Banco de Dados:** PostgreSQL `16+`.
- **Infraestrutura / Deploy:** Docker (build multi-stage em JRE 21 Alpine), Render (`render.yaml`) e suporte SPA para Vercel (`frontend/vercel.json`).

---

## Arquitetura e Estrutura do Projeto

O back-end adota uma arquitetura de **Monólito Modular em Camadas** e o front-end segue uma **Arquitetura Modular baseada em Features (Domínios)**:

```mermaid
flowchart LR
    UI["Front-end (React + Vite)"] -->|JWT Firebase| SEC["Spring Security + FirebaseFilter"]
    SEC --> CTRL["Controllers REST / SSE"]
    CTRL --> SRV["Services (Regras de Negócio)"]
    CTRL --> AI["Carollina AI (Spring AI + Gemini)"]
    AI -->|"@Tool (Leitura / HITL)"| SRV
    SRV --> REPO["Repositories (Spring Data JPA)"]
    REPO --> DB[("PostgreSQL")]
```

```text
Collina/
├── backend/
│   ├── Dockerfile
│   ├── .env.example
│   ├── pom.xml
│   └── src/
│       ├── main/java/br/ufs/dcomp/collina/
│       │   ├── chat/          # Carollina AI (controller, service, tools, dto, config)
│       │   ├── config/        # SecurityConfig, FirebaseConfig, SchedulingConfig
│       │   ├── controller/    # Endpoints REST por módulo (auth, associados, espacos, estoque, financeiro, funcionarios)
│       │   ├── dto/           # Records de entrada e saída por módulo
│       │   ├── exception/     # GlobalExceptionHandler e exceções de domínio
│       │   ├── model/         # Entidades JPA (@Entity) e enums
│       │   ├── repository/    # Interfaces Spring Data JPA
│       │   └── service/       # Regras de negócio, transações e agendadores
│       └── test/java/br/ufs/dcomp/collina/  # Testes unitários por módulo
├── frontend/
│   ├── .env.example
│   ├── vercel.json
│   └── src/
│       ├── components/        # Layout, Navbar, Sidebar (ChatSidebar), Modal
│       ├── config/            # Inicialização do Firebase Web SDK
│       ├── context/           # AuthContext
│       ├── features/          # associados, auth, dashboard, espacos, estoque, financeiro, funcionarios, pedidos
│       ├── routes/            # AppRoutes e ProtectedRoute (RBAC)
│       ├── services/          # api.ts (Axios + interceptor JWT) e serviços por domínio
│       ├── types/             # Tipagens globais TypeScript
│       └── utils/             # Formatadores e barramento de eventos do chat
├── Docs/                      # Documentação oficial do projeto (.pdf)
└── render.yaml                # Blueprint de deploy no Render
```

---

## Autenticação e Variáveis de Ambiente

O sistema utiliza **Firebase Authentication** no cliente e **Firebase Admin SDK** no servidor. Nenhuma credencial sensível é versionada no repositório — utilize os arquivos de referência `backend/.env.example` e `frontend/.env.example`.

### Variáveis do Back-end (`backend/.env.example`)

| Variável | Obrigatória | Descrição |
| :--- | :---: | :--- |
| `DB_URL` | Não* | JDBC do PostgreSQL (padrão: `jdbc:postgresql://localhost:5432/collina_db`) |
| `DB_USERNAME` / `DB_PASSWORD` | Não* | Credenciais do banco (padrão local: `postgres` / `postgres`) |
| `FIREBASE_CREDENTIALS_PATH` | Sim** | Caminho local para o JSON da conta de serviço do Firebase |
| `FIREBASE_CREDENTIALS_JSON` | Sim** | Alternativa ao caminho: conteúdo JSON completo em uma linha |
| `GEMINI_API_KEY` | Para IA | Chave da API do Google Gemini utilizada pela Carollina AI |
| `COLLINA_ADMIN_EMAILS` | Recomendada | Lista de e-mails (separados por vírgula) promovidos automaticamente a `ADMIN` |
| `COLLINA_CORS_ORIGINS` | Não | Origens permitidas no CORS (padrão: `http://localhost:5173`) |
| `COLLINA_RESERVAS_MAX_DIAS` | Não | Antecedência máxima em dias para reservas (padrão: `7`) |

*\* Padrões locais funcionam automaticamente se o PostgreSQL local usar `collina_db` / `postgres` / `postgres`.*  
*\*\* Informe `FIREBASE_CREDENTIALS_PATH`, `FIREBASE_CREDENTIALS_JSON` ou `GOOGLE_APPLICATION_CREDENTIALS`.*

### Variáveis do Front-end (`frontend/.env.example`)

Crie `frontend/.env` a partir de `frontend/.env.example` preenchendo:
- `VITE_API_URL` (padrão local: `http://localhost:8080`)
- `VITE_FIREBASE_API_KEY`, `VITE_FIREBASE_AUTH_DOMAIN`, `VITE_FIREBASE_PROJECT_ID`, `VITE_FIREBASE_STORAGE_BUCKET`, `VITE_FIREBASE_MESSAGING_SENDER_ID`, `VITE_FIREBASE_APP_ID`
- `VITE_RESERVAS_MAX_DIAS=7` e `VITE_GATEWAY_STUB=false` *(opcionais)*

---

## Como Executar Localmente

### Pré-requisitos
- **Java JDK 21**
- **Node.js 20+** e **npm**
- **PostgreSQL 16+**

### 1. Banco de dados
Crie o banco `collina_db` no PostgreSQL (porta `5432`). As tabelas são criadas e atualizadas automaticamente na inicialização pelo Hibernate (`spring.jpa.hibernate.ddl-auto=update`).

### 2. Back-end (Spring Boot)
Configure as variáveis de ambiente (`FIREBASE_CREDENTIALS_PATH`, `GEMINI_API_KEY` e, opcionalmente, `COLLINA_ADMIN_EMAILS`) e execute:

```bash
cd backend
./mvnw spring-boot:run
```

No Windows (PowerShell):
```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

A API ficará disponível em `http://localhost:8080`.

### 3. Front-end (React + Vite)
Crie `frontend/.env` com base em `frontend/.env.example` e execute:

```bash
cd frontend
npm install
npm run dev
```

A aplicação ficará disponível em `http://localhost:5173`.

---

## Testes Automatizados

### Back-end (JUnit 5 + Mockito)
A suíte unitária cobre as regras de negócio de Espaços/Reservas, Estoque, Funcionários/Escalas/RH e todo o módulo da Carollina AI (HITL, locks de concorrência, roteador de módulos, ferramentas e matriz RBAC):

```powershell
cd backend
.\mvnw.cmd test -Dtest="!CollinaApiApplicationTests"
```
*(No Linux/macOS, substitua `.\mvnw.cmd` por `./mvnw`. O teste de contexto completo `CollinaApiApplicationTests` exige credenciais válidas do Firebase configuradas no ambiente.)*

### Front-end (TypeScript + Build de Produção)
```bash
cd frontend
npm run build
```

---

## Deploy

- **Aplicação publicada:** https://collina-web.onrender.com
- **Back-end (Docker / Render):** empacotado via [backend/Dockerfile](backend/Dockerfile) (build multi-stage com Maven + Eclipse Temurin JRE 21 Alpine otimizado para containers de 512 MB) e descrito no blueprint [render.yaml](render.yaml), com health check em `/api/planos`.
- **Front-end (SPA):** preparado para hospedagem estática no Render ou Vercel (com rewrite configurado em [frontend/vercel.json](frontend/vercel.json)), apontando para o back-end via `VITE_API_URL`.

---

## Documentação e Coleções HTTP

Os artefatos de Engenharia de Software do projeto estão versionados em [`Docs/`](Docs/):

- [Requisitos](Docs/Requisitos.pdf)
- [Diagramas de Casos de Uso](Docs/Diagramas%20de%20casos%20de%20uso.pdf)
- [Arquitetura de Software](Docs/Arquitetura%20de%20Software.pdf)
- [Design do Sistema](Docs/Design_%20Collina.pdf)
- [Plano de Projeto](Docs/Plano%20de%20Projeto.pdf)
- [Manual do Usuário](Docs/Manual_do_Usuario_Collina.pdf)
- [Plano de Ensino](Docs/Plano_de_ensino.pdf)

Para testes manuais dos endpoints (REST Client / IntelliJ HTTP Client), o repositório também inclui coleções `.http` por módulo:
- [`chat.http`](backend/src/main/java/br/ufs/dcomp/collina/chat/chat.http)
- [`associados.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/associados/associados.http)
- [`espacos.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/espacos/espacos.http)
- [`estoque.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/estoque/estoque.http)
- [`financeiro.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/financeiro/financeiro.http) | [`financeiroMensalidades.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/financeiro/financeiroMensalidades.http) | [`pagamento.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/financeiro/pagamento.http)
- [`funcionarios.http`](backend/src/main/java/br/ufs/dcomp/collina/controller/funcionarios/funcionarios.http)

---

## Equipe

- **Davi Alves Matos**
- **Edno Bezerra Nascimento Junior**
- **Ian Marcel Santos Santana**
- **João Pedro Costa Cruz**
- **Nathan Alejandro Pereira Soares Ramirez**
- **Pedro Henrique Moura Andrade**
- **Ricardo Gomes Miranda**
