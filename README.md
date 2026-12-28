# Project FPS Legacy

Mod de otimização para Minecraft Java **1.21.11**, Fabric e Java 21. O projeto é desenvolvido com foco em computadores modestos e precisa preservar a estabilidade do jogo e a integridade dos mundos.

## Estado do projeto

**Fase 1.3.0-dev — Core + Diagnostics + Scheduler + Cache + Experimental Frame-Local Frustum Decision Cache + Adaptive Chunk Dispatch + HUD + Detailed CSV Benchmark.**

Implementado:

- Diagnósticos de FPS, frametime, 1% Low, P95/P99, ticks, heap/GC/CPU.
- Task Scheduler limitado, com worker conservador, fila limitada, prioridades, cancelamento e métricas.
- Cache LRU limitado e cache assíncrono com deduplicação de trabalhos e invalidação por geração.
- Telemetria opt-in das respostas vanilla de `Frustum.isVisible(Box)`.
- Cache experimental de decisões do frustum, opt-in e desativado por padrão. Só reutiliza resultados para a mesma instância de `Frustum` e a mesma instância imutável de `Box` dentro da mesma chamada de `WorldRenderer.render`; invalida entradas quando a posição ou a projeção do frustum muda.
- Perfil opt-in das fases do WorldRenderer.
- Telemetria do pipeline nativo de chunks: despacho de rebuild, envio de tarefa, agendamento, fila de prioridade/proximidade, execução CPU de mesh de chunk, ordenação translúcida e processamento da fila de upload.
- Leitura sob demanda dos contadores nativos do ChunkBuilder: tarefas programadas, seções aguardando upload, buffers livres, quantidade de chunks e estatísticas do ExecutorService vanilla (threads ativas/existentes, máximo/paralelismo e tarefas na fila quando disponíveis).
- Métricas de chunk agregadas com contadores thread-safe, pois parte do trabalho é executada em workers vanilla.
- Controle adaptativo de despacho de tarefas de chunk, baseado em frametime suavizado e carga atual do executor vanilla.
- Testes JUnit de agregação, desativação, reset e concorrência da telemetria de chunks.

**Importante:** o controle adaptativo não substitui o executor nem o agendador vanilla. Sob pressão sustentada, ele pode fazer `dequeueNearest` devolver `null` antes de retirar uma tarefa; a tarefa permanece na fila vanilla com sua prioridade original e será reconsiderada quando o agendador for chamado novamente. Nenhuma tarefa é cancelada ou descartada. O controle pode atrasar a atualização visual de chunks durante picos de carga e não garante aumento de FPS. Ele não muda a quantidade de threads do executor compartilhado.

## HUD de diagnóstico

O HUD é opcional e fica oculto por padrão. Pressione **F7** para mostrar ou esconder o painel. A tecla pode ser alterada em Opções → Controles → Teclas → Project FPS Legacy. O painel mostra FPS médio, 1% Low, frametime, memória, CPU, estado do controle adaptativo de chunks e o estado do benchmark. Um snapshot imutável é atualizado no máximo uma vez por segundo; a renderização do HUD usa largura fixa e não consulta MXBeans nem recalcula estatísticas a cada quadro.

## Benchmark automático

Pressione **F6** para iniciar ou cancelar um benchmark. A captura usa 10 segundos de aquecimento e 60 segundos de medição. Ao concluir, o mod grava um CSV local em `<pasta-do-jogo>/projectfpslegacy/benchmarks/`. O arquivo contém o resumo de FPS médio, 1% Low, frametime médio, P95/P99, pico de frametime, metadados técnicos do sistema, resolução do framebuffer, dimensão e posição em blocos, métricas de memória/CPU/ticks e snapshots dos perfis WorldRenderer, frustum e pipeline de chunks, além de uma linha por quadro capturado.

A gravação usa um buffer fixo pré-alocado; cálculos de resumo e escrita em disco ocorrem em uma thread separada, fora do caminho de renderização. A capacidade é de 65.536 quadros; amostras excedentes são contabilizadas como descartadas. Os metadados gravados ficam somente no CSV local; não incluem nome do mundo, nome do jogador, conta ou identificadores de rede. Nenhum dado é enviado para a internet.

Para comparar execuções, mantenha o mesmo mundo, posição, distância de renderização, resolução, configurações gráficas e mods. O benchmark mede frametime de parede do ciclo do cliente; não mede isoladamente o tempo da GPU.

## Comandos

- `/fpslegacy status` — mostra métricas gerais, Scheduler, visibilidade, perfil do renderizador e pipeline de chunks.
- **F7** — mostra/esconde o HUD de diagnóstico (reconfigurável nas opções de controles).
- **F6** — inicia/cancela o benchmark de 10 s de aquecimento + 60 s de captura.
- `/fpslegacy reset` — limpa as amostras de todos os módulos de diagnóstico.
- `/fpslegacy scheduler status` — mostra detalhes do Scheduler do mod.
- `/fpslegacy visibility on|off|status|reset` — controla a telemetria vanilla de frustum.
- `/fpslegacy visibility-cache on|off|status|reset` — mede ou ativa/desativa o cache experimental de decisões do frustum.
- `/fpslegacy render on|off|status|reset` — controla o perfil de tempos do WorldRenderer.
- `/fpslegacy chunks on|off|status|reset` — controla o perfil do pipeline de chunks.
- `/fpslegacy chunks adaptive status` — mostra o orçamento de despacho adaptativo.
- `/fpslegacy chunks adaptive on|off` — ativa ou desativa o back-pressure adaptativo.
- `/fpslegacy help` — mostra os comandos disponíveis.

A telemetria do pipeline de chunks fica ativa por padrão. Os contadores são agregados desde o último reset; as filas e buffers são consultados no momento do relatório. As medições são tempo de parede/CPU, não tempo de GPU. O controle adaptativo fica **desativado por padrão** nesta versão. Ele só começa a aplicar back-pressure depois de ser ativado com `/fpslegacy chunks adaptive on`. Após ativado, usa histerese para reagir a frametime alto sustentado ou acúmulo de uploads com poucos buffers livres. Ele preserva a fila vanilla e não altera a quantidade de threads. Para reverter imediatamente à agenda vanilla, use `/fpslegacy chunks adaptive off`. O cache experimental do frustum fica desativado por padrão; a taxa de acerto e o benchmark precisam demonstrar benefício antes de qualquer recomendação de uso contínuo.

## Interpretação do pipeline de chunks

- **Pedido de rebuild de section:** duração do encaminhamento de um pedido de reconstrução.
- **Envio de tarefa:** duração do envio da tarefa para a estrutura interna do ChunkBuilder.
- **Agendamento interno:** duração da rotina vanilla que despacha tarefas disponíveis.
- **Entrada/retirada da fila:** custo de inserir e retirar tarefas da fila de chunks, incluindo a seleção vanilla por proximidade.
- **Construção CPU do mesh:** tempo síncrono gasto no corpo de `RebuildTask.run`; mede a parte CPU que acontece antes de o método devolver seu `CompletableFuture`.
- **Ordenação translúcida:** tempo síncrono gasto no corpo de `SortTask.run`.
- **Processamento da fila de upload:** duração do método vanilla `ChunkBuilder.upload`. Não é uma medição de execução da GPU; pode incluir chamadas/esperas do driver no lado do cliente.

Média e máximo são acumulados desde o último reset. Uma chamada executada em worker thread é agregada com as demais; o resultado não representa um quadro específico. A fila é uma fotografia instantânea e pode mudar logo após a leitura. As estatísticas do ExecutorService são lidas sem alterar a configuração ou a ordem das tarefas. Implementações de executor não reconhecidas aparecem como N/D.

## Perfil do WorldRenderer

- **WorldRenderer.render:** duração total do método de renderização do mundo observada pelo cliente.
- **Extração do mundo:** do início de WorldRenderer.render até o evento Fabric END_EXTRACTION.
- **Preparação de estados:** tempo dos métodos vanilla que extraem estados de entidades e block entities.
- **Preparação de comandos:** tempo da preparação/submissão de comandos de renderização.
- **Passes de desenho:** intervalos delimitados pelos eventos de renderização do Fabric.

A média é calculada entre quadros ativos daquela fase; P95 e máximo também são calculados apenas entre esses quadros. Fases podem se sobrepor ou estar contidas umas nas outras; não some seus tempos como se fossem categorias mutuamente exclusivas. Esses valores são tempos de parede/CPU no cliente, não GPU timer queries.

## Regras obrigatórias para tarefas paralelas e cache

Tarefas em segundo plano devem receber apenas dados imutáveis capturados em uma thread segura. Elas não podem consultar nem modificar diretamente o mundo, entidades, blocos, estado do cliente ou objetos de renderização. Resultados precisam ser validados antes de serem aplicados na thread apropriada do Minecraft.

As chaves de cache devem representar todos os dados que influenciam o resultado, incluindo a geração da sessão/mundo e revisões dos dados relevantes. Os valores armazenados devem ser compactos e imutáveis. A capacidade limita a quantidade de entradas, não estima bytes ocupados por cada objeto.

Prioridades ordenam apenas as tarefas do próprio mod; não preemptam nem substituem a agenda interna do Minecraft. O limite de fila do Scheduler do mod controla tarefas aguardando execução, não as tarefas já em andamento.

## Métricas e interpretação geral

O tempo de quadro é a duração de parede entre a entrada e a saída do método principal de renderização do cliente. Ele representa o tempo do ciclo observado pelo cliente, não uma medição isolada de uso da GPU. Em configurações com llvmpipe, a renderização por software também consome CPU, portanto o tempo observado pode refletir a concorrência entre o jogo e o renderizador por software.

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
- Não substitui os mecanismos nativos de chunk scheduling do Minecraft.
- Não afirma ganhos de FPS: esta fase fornece métricas para orientar futuras otimizações do pipeline.
