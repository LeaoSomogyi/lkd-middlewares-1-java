# lkd-middlewares-1-java · Pipeline de middlewares no Spring Boot 4

[![CI](https://github.com/LeaoSomogyi/lkd-middlewares-1-java/actions/workflows/ci.yml/badge.svg)](https://github.com/LeaoSomogyi/lkd-middlewares-1-java/actions/workflows/ci.yml)

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 4.1](https://img.shields.io/badge/Spring%20Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![Spring MVC](https://img.shields.io/badge/Spring-MVC-6DB33F?logo=spring&logoColor=white)
![MongoDB 8](https://img.shields.io/badge/MongoDB-8-47A248?logo=mongodb&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-compose-2496ED?logo=docker&logoColor=white)
![k6](https://img.shields.io/badge/k6-load%20test-7D64FF?logo=k6&logoColor=white)
![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)

Este repositório é o **post #1** da série **"ASP.NET Core vs Spring Boot"** no LinkedIn. A ideia da série
**não é eleger um vencedor**: é mostrar, com código rodando, como cada stack resolve o mesmo problema e
onde cada uma brilha. Este é o lado **Java 25 + Spring Boot 4.1 (Spring MVC)**. O repo irmão, com o
**mesmo contrato HTTP e o mesmo formato de dados no MongoDB**, é o
[`lkd-middlewares-1-net`](https://github.com/LeaoSomogyi/lkd-middlewares-1-net) (.NET 10). O índice da série e
os textos dos posts ficam no [`lkd-java-vs-net-posts`](https://github.com/LeaoSomogyi/lkd-java-vs-net-posts).

Tema deste post: **o pipeline de uma requisição HTTP**, ou seja, o que acontece *antes* e *depois* do seu controller.

---

## Sumário

1. [O que este repo demonstra](#1-o-que-este-repo-demonstra)
2. [Arquitetura](#2-arquitetura)
3. [Como rodar](#3-como-rodar)
4. [Tour pelo código](#4-tour-pelo-código)
5. [Ordem de execução e pegadinhas](#5-ordem-de-execução-e-pegadinhas)
6. [Lado a lado com o ASP.NET Core](#6-lado-a-lado-com-o-aspnet-core)
7. [Testes](#7-testes)
8. [Performance (k6)](#8-performance-k6)
9. [Estrutura de pastas](#9-estrutura-de-pastas)
10. [Licença](#10-licença)

---

## 1. O que este repo demonstra

- **As três "camadas" de interceptação do Spring MVC**, cada uma no seu lugar:
  - **Servlet `Filter`** (`OncePerRequestFilter`): roda no container, *fora* do Spring MVC, para qualquer URL;
  - **`HandlerInterceptor`**: roda *dentro* do `DispatcherServlet`, já sabendo qual método do controller vai atender;
  - **`@RestControllerAdvice`**: traduz exceções em respostas HTTP.
- **Correlation Id** ponta a ponta: header `X-Correlation-Id` lido ou gerado, devolvido na resposta e
  presente em **todas** as linhas de log via **MDC** (`%X{correlationId}`).
- **Logging + tempo de resposta** com o header `X-Elapsed-Ms` e a pegadinha clássica de setar header
  *depois* do controller (resolvida com `ContentCachingResponseWrapper`).
- **API Key** (`X-Api-Key`) só nos métodos de escrita, implementada como `HandlerInterceptor`.
- **Erros padronizados em [RFC 9457 (Problem Details)](https://www.rfc-editor.org/rfc/rfc9457)** com
  `ProblemDetail`, `ResponseEntityExceptionHandler` e a extensão `correlationId`, sem vazar stack trace.
- Um endpoint didático, **`GET /api/pipeline/trace`**, que devolve a **ordem real** em que cada peça tocou a requisição.
- **MVC + Repository** com DTOs separados da entidade, **Spring Data MongoDB** e um documento no Mongo
  **byte a byte compatível** com o app .NET (sem `_class`, `price` em `decimal128`, `createdAt` em `date` UTC).
- **Bean Validation** com erros por campo no ProblemDetail.
- **Testes** com `@WebMvcTest` + MockMvc + `@MockitoBean` (sem Mongo).
- **Docker multi-stage**, `docker compose` com healthcheck e **teste de carga com k6** idêntico ao do repo .NET.

---

## 2. Arquitetura

### Camadas

```mermaid
flowchart LR
    Client([Cliente HTTP])

    subgraph Pipeline["Pipeline (pacote pipeline)"]
        direction TB
        F1[CorrelationIdFilter<br/><i>Servlet Filter</i>]
        F2[RequestTimingFilter<br/><i>Servlet Filter</i>]
        DS[DispatcherServlet]
        I1[ApiKeyInterceptor<br/><i>HandlerInterceptor</i>]
        ADV[GlobalExceptionHandler<br/><i>@RestControllerAdvice</i>]
        F1 --> F2 --> DS --> I1
    end

    subgraph App["Aplicação"]
        direction TB
        C[Controllers<br/>ProductController / PipelineController / HealthController]
        S[ProductService]
        R[[ProductRepository<br/><i>interface MongoRepository</i>]]
        C --> S --> R
    end

    DTO[(DTOs<br/>ProductRequest / ProductResponse)]
    DB[(MongoDB<br/>lkd.products)]

    Client --> F1
    I1 --> C
    C -. exceções .-> ADV
    I1 -. exceções .-> ADV
    C <--> DTO
    R --> DB
```

### Uma requisição `POST /api/products`, do começo ao fim

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente
    participant F1 as CorrelationIdFilter
    participant F2 as RequestTimingFilter
    participant D as DispatcherServlet
    participant I as ApiKeyInterceptor
    participant PC as ProductController
    participant S as ProductService
    participant R as ProductRepository (Mongo)
    participant A as GlobalExceptionHandler

    C->>F1: POST /api/products (X-Api-Key, JSON)
    F1->>F1: lê ou gera X-Correlation-Id, MDC.put, header na resposta
    F1->>F2: chain.doFilter()
    F2->>F2: start = nanoTime(), resposta vira ContentCachingResponseWrapper
    F2->>D: chain.doFilter()
    D->>D: HandlerMapping escolhe ProductController#create
    D->>I: preHandle()
    alt sem X-Api-Key ou chave errada
        I-->>D: throw InvalidApiKeyException
        D->>A: HandlerExceptionResolver
        A-->>D: 401 ProblemDetail
    else chave ok
        D->>PC: desserializa o JSON + Bean Validation (@Valid)
        alt corpo inválido
            PC-->>A: MethodArgumentNotValidException
            A-->>D: 400 ProblemDetail com "errors"
        else corpo válido
            PC->>S: create(request)
            S->>R: save(product)
            R-->>S: product com _id
            S-->>PC: ProductResponse
            PC-->>D: 201 Created + Location
        end
    end
    D-->>F2: corpo fica no buffer (ainda não foi para o cliente)
    F2->>F2: setHeader(X-Elapsed-Ms), log "POST /api/products -> 201 em X ms"
    F2->>F2: copyBodyToResponse()
    F2-->>F1: retorno
    F1->>F1: MDC.remove("correlationId")
    F1-->>C: resposta com X-Correlation-Id e X-Elapsed-Ms
```

### Formato no MongoDB (compartilhado com o .NET)

Banco `lkd`, coleção `products`:

```js
{
  _id: ObjectId("665f1f77bcf86cd799439011"),
  name: "Teclado",
  sku: "KB-001",
  price: NumberDecimal("199.90"),   // decimal128: @Field(targetType = FieldType.DECIMAL128)
  stock: 10,                        // int32
  createdAt: ISODate("2026-12-03T01:00:00.000Z")
}
```

Sem o campo `_class`, que o Spring Data grava por padrão. Ele é desligado em
[`MongoConfig`](src/main/java/br/com/leaosomogyi/lkd/middlewares/config/MongoConfig.java) para o documento
ser idêntico ao gravado pelo app .NET. Um produto criado por um app é lido pelo outro.

> **Por que `MongoRepository` e não `MongoTemplate`?** É o caminho idiomático do Spring: a interface
> [`ProductRepository`](src/main/java/br/com/leaosomogyi/lkd/middlewares/repository/ProductRepository.java)
> estende `MongoRepository<Product, String>` e o Spring Data gera a implementação em tempo de execução. O
> service depende só da interface. No .NET a implementação com `MongoDB.Driver` é escrita à mão.

---

## 3. Como rodar

**Pré-requisito: só Docker** (com Docker Compose v2). Nada de JDK ou Maven na máquina.

```bash
git clone https://github.com/LeaoSomogyi/lkd-middlewares-1-java.git
cd lkd-middlewares-1-java
docker compose up --build
```

A API sobe em **http://localhost:8081** (o repo .NET usa a 8082, então dá para rodar os dois juntos).

**Swagger UI: http://localhost:8081/swagger** (documento OpenAPI em
[`/openapi/v1.json`](http://localhost:8081/openapi/v1.json)). Para testar uma escrita por lá:

1. Clique em **Authorize**.
2. Informe `lkd-demo-key`, confirme em **Authorize** e feche a janela.
3. Abra `POST /api/products`, clique em **Try it out** e em **Execute** (o corpo de exemplo já vem preenchido).

| Variável | Default | Para quê |
|---|---|---|
| `MONGODB_URI` | `mongodb://localhost:27017/lkd` (no compose: `mongodb://mongo:27017/lkd`) | conexão com o Mongo |
| `APP_API_KEY` | `lkd-demo-key` | chave exigida em POST/PUT/DELETE |

### Testando todos os endpoints com `curl`

```bash
BASE=http://localhost:8081
KEY=lkd-demo-key

# Health (simples, para paridade com o .NET) e o health completo do Actuator
curl -i $BASE/health
curl -s $BASE/actuator/health

# Criar produto (201 + Location)
curl -i -X POST $BASE/api/products \
  -H "Content-Type: application/json" -H "X-Api-Key: $KEY" \
  -d '{"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}'

# Guarde o id devolvido
ID=$(curl -s -X POST $BASE/api/products \
  -H "Content-Type: application/json" -H "X-Api-Key: $KEY" \
  -d '{"name":"Mouse","sku":"MS-001","price":89.90,"stock":25}' | sed -E 's/.*"id":"([^"]+)".*/\1/')
echo $ID

# Listar e buscar por id
curl -s $BASE/api/products
curl -i $BASE/api/products/$ID

# Atualizar (200) e remover (204)
curl -i -X PUT $BASE/api/products/$ID \
  -H "Content-Type: application/json" -H "X-Api-Key: $KEY" \
  -d '{"name":"Mouse Gamer","sku":"MS-001","price":129.90,"stock":20}'
curl -i -X DELETE $BASE/api/products/$ID -H "X-Api-Key: $KEY"

# 404 ProblemDetail (id inexistente e id que nem é ObjectId)
curl -i $BASE/api/products/665f1f77bcf86cd799439011
curl -i $BASE/api/products/nao-e-um-objectid

# 401 ProblemDetail: escrita sem API key (e com chave errada)
curl -i -X POST $BASE/api/products -H "Content-Type: application/json" \
  -d '{"name":"Teclado","sku":"KB-001","price":199.90,"stock":10}'
curl -i -X DELETE $BASE/api/products/$ID -H "X-Api-Key: errada"

# 400 ProblemDetail com "errors" por campo
curl -i -X POST $BASE/api/products \
  -H "Content-Type: application/json" -H "X-Api-Key: $KEY" \
  -d '{"name":"","sku":"","price":0,"stock":-1}'

# 500 ProblemDetail: exceção não tratada, sem stack trace na resposta
curl -i $BASE/api/pipeline/boom

# A ordem do pipeline, com um correlation id seu
curl -s $BASE/api/pipeline/trace -H "X-Correlation-Id: meu-id-123"
```

Resposta do `trace`:

```json
{
  "correlationId": "meu-id-123",
  "stack": "spring-boot-4",
  "steps": [
    "CorrelationIdFilter",
    "RequestTimingFilter",
    "DispatcherServlet",
    "ApiKeyInterceptor(skipped: GET)",
    "PipelineController.trace"
  ]
}
```

Exemplo de 401 (`Content-Type: application/problem+json`):

```json
{
  "type": "https://tools.ietf.org/html/rfc9110#section-15.5.2",
  "title": "Unauthorized",
  "status": 401,
  "detail": "Missing X-Api-Key header.",
  "instance": "/api/products",
  "correlationId": "0b6c7d1e-4f0a-4f7e-9a51-3c2b8f1d9e77"
}
```

E nos logs do container, todas as linhas da mesma requisição carregam o mesmo id:

```text
2026-12-03T01:00:00.123Z  INFO [0b6c7d1e-...] b.c.l.l.middlewares.service.ProductService : Product created id=665f... sku=KB-001
2026-12-03T01:00:00.125Z  INFO [0b6c7d1e-...] b.c.l.l.m.pipeline.RequestTimingFilter     : POST /api/products -> 201 em 12.48 ms
```

Para ver o documento cru no Mongo:

```bash
docker compose exec mongo mongosh lkd --quiet --eval 'db.products.find().limit(3)'
```

Para derrubar tudo (incluindo o volume do Mongo): `docker compose down -v`.

---

## 4. Tour pelo código

| Peça do pipeline | Arquivo | O que faz |
|---|---|---|
| 1. Correlation Id | [`pipeline/CorrelationIdFilter.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/CorrelationIdFilter.java) | `OncePerRequestFilter` com `@Order(HIGHEST_PRECEDENCE)`. Lê/gera o `X-Correlation-Id`, devolve no header, coloca no MDC e limpa no `finally`. Rejeita valores suspeitos (anti log injection). |
| 2. Logging + timing | [`pipeline/RequestTimingFilter.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/RequestTimingFilter.java) | Segundo filter. Usa `ContentCachingResponseWrapper` para conseguir setar `X-Elapsed-Ms` depois do controller e loga `METHOD PATH -> STATUS em X ms`. |
| (marcador) | [`pipeline/DispatcherServletTraceInterceptor.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/DispatcherServletTraceInterceptor.java) | Só instrumentação: o primeiro interceptor anota `"DispatcherServlet"` no trace, marcando a entrada no Spring MVC. |
| 3. API Key | [`pipeline/ApiKeyInterceptor.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/ApiKeyInterceptor.java) | `HandlerInterceptor.preHandle`. GET passa; POST/PUT/PATCH/DELETE exigem `X-Api-Key` (comparação em tempo constante). Chave inválida: lança `InvalidApiKeyException`. |
| Registro dos interceptors | [`config/WebConfig.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/config/WebConfig.java) | `WebMvcConfigurer.addInterceptors` com path pattern `/api/**` e ordem explícita. |
| 4. Exceções em ProblemDetail | [`pipeline/GlobalExceptionHandler.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/GlobalExceptionHandler.java) | `@RestControllerAdvice` estendendo `ResponseEntityExceptionHandler`. 404/401/500 + validação (400) e enriquecimento de todo ProblemDetail com `type`, `instance` e `correlationId`. |
| OpenAPI / Swagger | [`config/OpenApiConfig.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/config/OpenApiConfig.java) | Bean `OpenAPI` (título, versão, esquema `ApiKey`). Só as escritas levam `@SecurityRequirement`; o resto o springdoc deduz dos controllers em runtime. Os Filters também envolvem a UI; os interceptors (`/api/**`) não. |
| Trace por requisição | [`pipeline/PipelineTrace.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/pipeline/PipelineTrace.java) | Lista guardada em `request.setAttribute("pipeline.trace", ...)`. |
| Endpoints didáticos | [`controller/PipelineController.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/controller/PipelineController.java) | `/api/pipeline/trace` e `/api/pipeline/boom`. |
| CRUD | [`controller/ProductController.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/controller/ProductController.java) | Controller "limpo": sem try/catch, sem checar header, sem medir tempo. |
| Regras | [`service/ProductService.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/service/ProductService.java) | Valida ObjectId, lança `ProductNotFoundException`, trunca `createdAt` em milissegundos. |
| Persistência | [`repository/ProductRepository.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/repository/ProductRepository.java) / [`domain/Product.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/domain/Product.java) / [`config/MongoConfig.java`](src/main/java/br/com/leaosomogyi/lkd/middlewares/config/MongoConfig.java) | `MongoRepository`, mapeamento `decimal128` e remoção do `_class`. |
| Configuração | [`application.yml`](src/main/resources/application.yml) | rotas do springdoc, `spring.mongodb.uri`, `app.api-key`, `spring.mvc.problemdetails.enabled`, pattern de log com `%X{correlationId}`. |

---

## 5. Ordem de execução e pegadinhas

```text
Tomcat
 └─ CorrelationIdFilter            @Order(HIGHEST_PRECEDENCE)       ← Servlet Filter (qualquer URL)
     └─ RequestTimingFilter        @Order(HIGHEST_PRECEDENCE + 1)   ← Servlet Filter
         └─ DispatcherServlet                                        ← começa o Spring MVC
             ├─ HandlerMapping: escolhe o método do controller
             ├─ DispatcherServletTraceInterceptor.preHandle (order 0)
             ├─ ApiKeyInterceptor.preHandle                (order 1, /api/**)
             ├─ desserialização do JSON + @Valid
             ├─ Controller → Service → Repository
             ├─ @RestControllerAdvice (se algo lançou exceção dentro do DispatcherServlet)
             └─ interceptors: postHandle / afterCompletion (ordem inversa)
```

**Pegadinhas que valem ouro:**

1. **Header depois do commit da resposta.** Quando o controller retorna, o Jackson escreve o corpo direto
   no `OutputStream`. Passou do buffer do Tomcat, a resposta é *commitada*: status e headers já foram para
   o cliente, e um `setHeader` depois disso é **ignorado em silêncio**, sem exceção nem log. Por isso o
   `RequestTimingFilter` envolve a resposta num `ContentCachingResponseWrapper`, que segura o corpo, recebe
   o header e só então faz `copyBodyToResponse()`. O preço é o corpo inteiro em memória, o que não serve
   para streaming/SSE. No ASP.NET Core a solução é `Response.OnStarting(...)`, um callback disparado
   imediatamente antes dos headers saírem, sem bufferizar nada.
2. **Filter vs Interceptor vs Advice.** O Filter é Servlet puro: não sabe qual controller vai rodar e
   exceções lançadas nele **não passam pelo `@RestControllerAdvice`** (caem no `/error` do Boot). O
   Interceptor já conhece o `handler` (o `HandlerMethod`) e é registrado com path patterns. O Advice só vê
   o que acontece dentro do `DispatcherServlet`.
3. **Interceptor lança, Advice responde.** Em vez de escrever o 401 "na mão" no `HttpServletResponse`, o
   `ApiKeyInterceptor` lança `InvalidApiKeyException`. Como o `preHandle` roda dentro do
   `DispatcherServlet`, a exceção passa pelos `HandlerExceptionResolver`s e chega ao mesmo advice. Resultado:
   **um único lugar** monta ProblemDetails.
4. **A API key é checada ANTES da validação do corpo.** O `preHandle` roda antes da desserialização e do
   `@Valid`, então um POST sem chave **e** com corpo inválido devolve **401**, não 400. No ASP.NET Core,
   com `[ApiController]`, o `ModelStateInvalidFilter` é um action filter com ordem -2000 e roda *antes* de
   um action filter de API key com ordem padrão. Vale testar o mesmo request no repo irmão.
5. **MDC é por thread.** O Tomcat reaproveita threads, então o `MDC.remove` no `finally` é obrigatório (senão
   a próxima requisição herda o id). Em código assíncrono ou com threads virtuais o contexto precisa ser
   propagado explicitamente. No .NET, `BeginScope` usa `AsyncLocal` e acompanha o `await` naturalmente.
6. **`@Order` decide quem envolve quem.** Menor valor = mais externo. O Boot também registra filtros
   próprios (encoding, `RequestContextFilter`, `FormContentFilter`, observabilidade do Actuator...). Sem
   `@Order` explícito, seu filter cai em `LOWEST_PRECEDENCE`, depois de todos eles.
7. **`ResponseEntityExceptionHandler` faz muita coisa de graça.** JSON malformado, 405, 415, rota
   inexistente (`NoResourceFoundException`) e validação já viram ProblemDetail. Sobrescrevendo
   `handleExceptionInternal`, todos ganham `type`, `instance` e `correlationId` num ponto só.
8. **Data com precisão de milissegundos.** O BSON `date` guarda ms. O service trunca o `Instant` já na
   criação para que a resposta do POST seja igual ao que um GET (Java ou .NET) vai ler depois.

---

## 6. Lado a lado com o ASP.NET Core

| Conceito | Spring Boot 4 (este repo) | ASP.NET Core 10 ([repo irmão](https://github.com/LeaoSomogyi/lkd-middlewares-1-net)) |
|---|---|---|
| Unidade básica do pipeline | Servlet `Filter` / `OncePerRequestFilter` | Middleware (`InvokeAsync(HttpContext)`) |
| Ordem do pipeline | `@Order` / `Ordered` (menor = mais externo) | Ordem das chamadas `app.Use...()` no `Program.cs` |
| "Chamar o próximo" | `chain.doFilter(request, response)` | `await next(context)` |
| Interceptar já sabendo a action | `HandlerInterceptor` (`preHandle`/`postHandle`/`afterCompletion`) | MVC Filters (`IActionFilter`, `IAsyncActionFilter`...) |
| Registrar por rota | `InterceptorRegistry.addPathPatterns("/api/**")` | Atributo na action/controller, `ServiceFilter`/`TypeFilter` |
| Header depois do controller | `ContentCachingResponseWrapper` | `Response.OnStarting(...)` |
| Contexto de log | MDC (SLF4J/Logback), `%X{correlationId}` | `ILogger.BeginScope`, `IncludeScopes` |
| Estado por requisição | `request.setAttribute(...)` | `HttpContext.Items[...]` |
| Exceções globais | `@RestControllerAdvice` + `ResponseEntityExceptionHandler` | `IExceptionHandler` + `UseExceptionHandler()` |
| Problem Details | `ProblemDetail` + `spring.mvc.problemdetails.enabled` | `AddProblemDetails()` / `ProblemDetails` |
| Validação | Bean Validation (`@Valid`, `@NotBlank`, `@Positive`) | DataAnnotations + `[ApiController]` |
| OpenAPI / Swagger | `springdoc-openapi` (comunidade, gera por reflexão em runtime) | `Microsoft.AspNetCore.OpenApi` (nativo) + Swagger UI do Swashbuckle |
| Config | `application.yml` + env (`APP_API_KEY`) | `appsettings.json` + env (`App__ApiKey`) |
| Mongo | Spring Data `MongoRepository` | `MongoDB.Driver` + repository manual |
| Testes de API | `@WebMvcTest` + `MockMvc` + `@MockitoBean` | `WebApplicationFactory<Program>` + xUnit |

---

## 7. Testes

Os testes do pipeline e do CRUD usam **`@WebMvcTest`**, um *slice* que sobe só a camada web: Filters, Interceptors,
`@RestControllerAdvice` e Controllers. O `ProductService` é substituído por um mock com **`@MockitoBean`** (no
Boot 4 o antigo `@MockBean` foi removido). Não precisa de Mongo e o MockMvc aplica os Servlet Filters na
mesma ordem do app real.

| Teste | Cobre |
|---|---|
| [`PipelineTest`](src/test/java/br/com/leaosomogyi/lkd/middlewares/pipeline/PipelineTest.java) | correlation id gerado/propagado/sanitizado, `X-Elapsed-Ms`, 401 sem/errada API key, 500 ProblemDetail sem vazamento, ordem do trace |
| [`OpenApiTest`](src/test/java/br/com/leaosomogyi/lkd/middlewares/config/OpenApiTest.java) | (`@SpringBootTest`, também sem Mongo) documento e UI sem API key, `security` só nas escritas, assets passando pelos Filters, 404 de recurso estático e trace inalterados |
| [`ProductControllerTest`](src/test/java/br/com/leaosomogyi/lkd/middlewares/controller/ProductControllerTest.java) | formato JSON, 201 + Location, 400 com `errors`, 404 ProblemDetail, PUT/DELETE, `/health` |

Com JDK 25 e Maven 3.9 instalados:

```bash
mvn test
```

Ou só com Docker, sem instalar nada:

```bash
docker run --rm -v "$PWD":/workspace -w /workspace maven:3.9-eclipse-temurin-25 mvn -B test
```

> O build da imagem (`Dockerfile`) usa `-DskipTests` de propósito: a imagem não depende de nada além do código.

> **Por que `@WebMvcTest` na maioria?** Porque o assunto é o pipeline web. (O `OpenApiTest` é a exceção: o
> slice não carrega as auto-configurações do springdoc.) No Boot 4 o
> `@WebMvcTest` mora em `org.springframework.boot.webmvc.test.autoconfigure` e vem do
> `spring-boot-starter-webmvc-test`. Como o slice não carrega auto-configurações de Mongo, não é preciso
> excluir nada.

---

## 8. Performance (k6)

O script [`perf/load.js`](perf/load.js) é **idêntico** nos dois repos (só muda `BASE_URL`, via env):

1. **setup**: espera o `/health`, cria **50 produtos** (com API key) e descobre o `stack` pelo `/api/pipeline/trace`;
2. **cenário** `constant-vus`: **50 VUs por 30s**, cada iteração faz `GET /api/products/{id}` (id aleatório) + `GET /api/pipeline/trace`;
3. **thresholds** de p95 por endpoint e taxa de erro < 1%;
4. **summary** com `avg`, `p(50)`, `p(95)`, `p(99)` no stdout e em `perf/results/summary-<stack>.json`.

```bash
# 1) suba o app (se ainda não estiver de pé)
docker compose up --build -d

# 2) rodada "fria" (JVM recém-iniciada, JIT ainda aquecendo)
docker compose --profile perf run --rm k6

# 3) rodada "quente" (mesmo container, logo em seguida)
docker compose --profile perf run --rm k6
```

O resultado fica em `perf/results/summary-spring-boot-4.json` (cada rodada sobrescreve a anterior; renomeie
se quiser guardar as duas).

**Como interpretar:**

- O objetivo é medir o **custo do pipeline** (correlation id, timing, interceptor e serialização) em
  requisições simples, **não** fazer um benchmark definitivo de Java vs .NET.
- Compare **p95/p99** (cauda), não só a média.
- A **primeira rodada** inclui o aquecimento do JIT (C1/C2). A segunda mostra o regime estável. Compare
  fria com fria e quente com quente entre as stacks.
- Rode **na mesma máquina**, um app por vez, com os **mesmos limites** (`cpus: "2"`, `mem_limit: 1g` no compose).
- O `GET /api/products/{id}` inclui o round-trip no Mongo. O `GET /api/pipeline/trace` mede o pipeline praticamente puro.
- Lembre do custo do `ContentCachingResponseWrapper` (o corpo inteiro passa por um buffer extra).

### Resultados

_(preenchido após a validação local)_

| Cenário | Endpoint | avg | p50 | p95 | p99 | req/s |
|---|---|---|---|---|---|---|
| Frio | `GET /api/products/{id}` | | | | | |
| Frio | `GET /api/pipeline/trace` | | | | | |
| Quente | `GET /api/products/{id}` | | | | | |
| Quente | `GET /api/pipeline/trace` | | | | | |

---

## 9. Estrutura de pastas

```text
lkd-middlewares-1-java/
├── Dockerfile                      # multi-stage: maven:3.9-eclipse-temurin-25 → eclipse-temurin:25-jre
├── docker-compose.yml              # mongo:8 + app (8081) + k6 (profile "perf")
├── pom.xml                         # Spring Boot 4.1.2, Java 25
├── perf/
│   ├── load.js                     # script k6 (idêntico ao do repo .NET)
│   └── results/                    # summaries gerados pelo k6
└── src/
    ├── main/
    │   ├── java/br/com/leaosomogyi/lkd/middlewares/
    │   │   ├── LkdMiddlewaresApplication.java
    │   │   ├── config/             # WebConfig (interceptors), MongoConfig (sem _class), OpenApiConfig
    │   │   ├── controller/         # ProductController, PipelineController, HealthController
    │   │   ├── domain/             # Product (@Document "products")
    │   │   ├── dto/                # ProductRequest, ProductResponse, TraceResponse, ProductMapper
    │   │   ├── pipeline/           # Filters, Interceptors, GlobalExceptionHandler, PipelineTrace
    │   │   ├── repository/         # ProductRepository (MongoRepository)
    │   │   └── service/            # ProductService, ProductNotFoundException
    │   └── resources/
    │       └── application.yml
    └── test/java/br/com/leaosomogyi/lkd/middlewares/
        ├── config/OpenApiTest.java
        ├── controller/ProductControllerTest.java
        └── pipeline/PipelineTest.java
```

---

## 10. Licença

Distribuído sob a licença **MIT**. Veja [`LICENSE`](LICENSE).

Feito por **Leão Somogyi** ([@LeaoSomogyi](https://github.com/LeaoSomogyi)) como parte da série *ASP.NET Core vs Spring Boot*.
