# Project FPS Legacy

Mod de otimização para Minecraft Java **1.21.11**, Fabric e Java 21. O projeto é desenvolvido com foco em computadores modestos e precisa preservar a estabilidade do jogo e a integridade dos mundos.

## Estado do projeto

**Fase 0.5.0-dev — Core + Diagnostics + Scheduler + Cache + Visibility Telemetry + World Render Profiling.**

Implementado:

- Diagnósticos de FPS, frametime, 1% Low, P95/P99, ticks, heap/GC/CPU.
- Task Scheduler limitado, com worker conservador, fila limitada, prioridades, cancelamento e métricas.
- Cache LRU limitado e cache assíncrono com deduplicação de trabalhos e invalidação por geração.
- Telemetria opt-in das respostas vanilla de `Frustum.isVisible(Box)`.
- Perfil opt-in de tempos das fases do WorldRenderer: render total, extração geral, preparação de estados de entidades e blocos com entidade, submissão de comandos e passagens de desenho.
- Janela limitada a 1.200 quadros para tempos de renderização.
- Testes JUnit para cache, telemetria de frustum e agregação/limite do perfil de renderização.

**Importante:** o perfil mede tempo de parede/CPU no cliente, não tempo de execução da GPU. A telemetria não altera o comportamento de renderização. Ainda não foi implementado culling próprio nem qualquer supressão de elementos vanilla.

## Comandos

- `/fpslegacy status` — mostra métricas gerais, Scheduler, visibilidade e perfil do renderizador.
- `/fpslegacy reset` — limpa as amostras dos diagnósticos.
- `/fpslegacy scheduler status` — mostra detalhes do Scheduler.
- `/fpslegacy visibility on|off|status|reset` — controla a telemetria vanilla de frustum.
- `/fpslegacy render on` — ativa o perfil de tempos do renderizador.
- `/fpslegacy render off` — desativa o perfil.
- `/fpslegacy render status` — mostra as métricas por fase.
- `/fpslegacy render reset` — limpa o histórico de renderização.
- `/fpslegacy help` — mostra os comandos disponíveis.

O perfil de renderização fica desativado por padrão. Quando ativo, usa temporizadores de parede em métodos do WorldRenderer e eventos de renderização do Fabric. As medições incluem a sobrecarga mínima das chamadas de temporização e não são equivalentes a GPU timer queries.

## Interpretação do perfil

- **WorldRenderer.render:** duração total do método de renderização do mundo observada pelo cliente.
- **Extração do mundo:** do início de WorldRenderer.render até o evento Fabric END_EXTRACTION.
- **Preparação de estados de entidades:** tempo do método vanilla que extrai estados de renderização das entidades.
- **Preparação de estados de blocos com entidade:** tempo do método vanilla que extrai estados de renderização dos block entities.
- **Preparação de comandos:** tempo de preparação/submissão dos comandos de renderização de entidades e block entities.
- **Passe de desenho entidades + blocos com entidade:** intervalo entre os eventos BEFORE_ENTITIES e AFTER_ENTITIES do Fabric.
- **Passe principal do mundo:** intervalo entre START_MAIN e END_MAIN do Fabric.

A média é calculada entre quadros ativos daquela fase; P95 e máximo também são calculados apenas entre esses quadros. Fases sem chamada em um quadro não entram no denominador da média ativa. As fases podem se sobrepor ou estar contidas umas nas outras; não some seus tempos como se fossem categorias mutuamente exclusivas.

Os eventos de renderização são pontos de observação da API Fabric; renderizadores de terceiros podem reorganizar ou combinar passes. As métricas devem ser interpretadas como intervalos observados neste ambiente, não como medições universais.

## Regras obrigatórias para tarefas paralelas e cache

Tarefas em segundo plano devem receber apenas dados imutáveis capturados em uma thread segura. Elas não podem consultar nem modificar diretamente o mundo, entidades, blocos, estado do cliente ou objetos de renderização. Resultados precisam ser validados antes de serem aplicados na thread apropriada do Minecraft.

As chaves de cache devem representar todos os dados que influenciam o resultado, incluindo a geração da sessão/mundo e revisões dos dados relevantes. Os valores armazenados devem ser compactos e imutáveis. A capacidade limita a quantidade de entradas, não estima bytes ocupados por cada objeto.

Prioridades ordenam apenas as tarefas do próprio mod; não preemptam nem substituem a agenda interna do Minecraft. O limite de fila controla tarefas aguardando execução, não as tarefas já em andamento.

## Métricas e interpretação

O tempo de quadro é a duração de parede entre a entrada e a saída do método principal de renderização do cliente. Ele representa o tempo do ciclo observado pelo cliente, não uma medição isolada de uso da GPU. Em configurações com llvmpipe, a renderização por software também consome CPU, portanto o tempo observado pode refletir a concorrência entre o jogo e o renderizador por software.

A janela de renderização e as janelas de tick armazenam no máximo 1.200 amostras cada. A coleta de memória/CPU ocorre apenas quando o relatório é solicitado.

`1% Low` é o inverso da média do frametime dos 1% quadros mais lentos. Com poucas amostras, esse indicador pode variar bastante. P95 e P99 são percentis de frametime; valores menores são melhores.

A taxa de rejeição de frustum é a proporção de consultas `isVisible(Box)` que retornaram `false`, não a proporção de entidades ou chunks que não foram desenhados. Não use esse valor isoladamente para estimar o custo total de renderização.

## Compilação e testes

O workflow do GitHub Actions instala Java 21 e Gradle 9.2.1 e executa `gradle clean build`, incluindo a suíte JUnit.

Para compilar localmente, use Gradle 9.2.1 ou superior compatível com o plugin Loom 1.14 e execute:

```bash
gradle clean build
```

O JAR remapeado fica em `build/libs/`.

## Compatibilidade e limites

- Minecraft 1.21.11; Fabric; Java 21.
- Client-only nesta fase.
- Não exige Sodium.
- Não exige Vulkan nem OpenGL 3.3+.
- Não altera folhas, água, transparência, iluminação, partículas, entidades ou chunks.
- Não realiza chamadas OpenGL em threads secundárias.
- Não afirma ganhos de FPS: o módulo desta fase mede o pipeline para direcionar futuras otimizações.
