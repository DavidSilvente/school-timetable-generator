# Investigación técnica, de dominio y de mercado: School Timetable Generator

La construcción de una plataforma profesional de generación y gestión de horarios escolares en el contexto español exige equilibrar tres frentes con la misma rigurosidad: la complejidad real de la normativa docente y las plataformas administrativas autonómicas, las deficiencias de experiencia de usuario y diagnóstico de las herramientas consolidadas, y una arquitectura de optimización desacoplada capaz de producir soluciones factibles, estables y explicables. La evidencia revisada apunta a que el éxito del proyecto no dependerá únicamente de elegir un motor de resolución potente, sino de resolver dos fricciones donde incluso los líderes del mercado presentan carencias: la explicación comprensible de conflictos multirrecurso antes y después de generar el horario, y la edición visual fluida con regeneración parcial sin destruir la planificación existente.

En el plano algorítmico, el High School Timetabling Problem (HSTT) es un problema NP-duro en el que la literatura y las competiciones internacionales (ITC 2011) muestran un dominio claro de enfoques híbridos y metaheurísticas guiadas (como construcción inicial más Simulated Annealing e Iterated Local Search o Adaptive Large Neighborhood Search) para instancias reales grandes, mientras que los métodos exactos (ILP/CP-SAT) destacan en subproblemas, comprobación de infactibilidad y extracción de núcleos mínimos de conflicto. Para una implementación en Java con Spring Boot, los candidatos más sólidos son Timefold Solver (continuación de OptaPlanner, con licencia Apache 2.0 en Community Edition) y Google OR-Tools CP-SAT (ortools-java 9.15.6755), aunque con una salvedad crítica: no existe un benchmark independiente unificado en la literatura analizada que enfrente directamente a ambos sobre las mismas instancias XHSTT, por lo que la elección definitiva deberá validarse experimentalmente. Además, en Timefold deben vigilarse los límites entre Community y Enterprise: capacidades clave para el producto como ScoreAnalysis, la resolución multihilo, partitioned search y nearby selection son exclusivas de la edición comercial.

A nivel de producto y frontend, el nicho de diferenciación más prometedor frente a herramientas de escritorio como Peñalara GHC, HorW o FET reside en ofrecer una aplicación web multiplataforma, un editor matricial a medida con dnd-kit (en lugar de forzar calendarios de reuniones con vistas de recursos de pago) y un flujo de validación previa que traduzca conflictos formales (Minimal Unsatisfiable Subsets, MUS) a lenguaje cotidiano de jefatura de estudios.

## 1. Investigación de dominio: operativa real de horarios escolares en España

La elaboración de horarios en un centro educativo español dista mucho de ser una simple asignación de sesiones a huecos libres. En los documentos oficiales de planificación (PGA y Planes de Centro) de institutos de Secundaria y Formación Profesional, la tarea recae sobre la jefatura de estudios y coordina simultáneamente criterios pedagógicos, disponibilidad legal del profesorado, asignación de departamentos y ocupación mensual de espacios.

En la práctica, el problema se ve especialmente tensado por cuatro dinámicas habituales del curso real. En primer lugar, las guardias deben cubrir las necesidades del centro y repartirse de forma equitativa entre el claustro, variando según la carga horaria semanal de obligada permanencia o las reducciones de jornada (por ejemplo, medias jornadas que ajustan docencia directa y guardias). En segundo lugar, los desdobles y optativas simultáneas en ESO exigen agrupar franjas compartidas donde un mismo grupo de alumnos se divide entre varios docentes y aulas. En tercer lugar, la normativa autonómica asigna paquetes de horas lectivas de reducción para jefaturas de estudios, adjuntías, jefaturas de departamento y planes específicos en función del número de unidades del centro. Finalmente, en Formación Profesional (FP), la distribución semanal no siempre es estática durante todo el curso: determinados módulos de 2.º curso, Proyecto y FCT pueden prorratearse o variar en distintos periodos del año académico, exigiendo horarios personales diferenciados por periodo y el ajuste de horas liberadas cuando el alumnado realiza prácticas en empresa. A todo ello se suman criterios pedagógicos cualitativos, como evitar la coincidencia de ciertas materias en las últimas horas de la jornada o coordinar horarios con orientación y tutorías.

### Interoperabilidad crítica con gestores autonómicos

Una barrera de entrada real en el mercado español es la integración con las plataformas oficiales de las consejerías de educación. La jefatura de estudios rara vez quiere teclear manualmente cientos de docentes, materias, grupos y aulas, ni transcribir a mano el horario resuelto al sistema oficial. Las herramientas consolidadas basan su adopción en flujos bidireccionales mediante ficheros XML: exportar la carga inicial desde el portal autonómico, importar y ajustar tramos y recreos en el generador, y reimportar el horario definitivo de vuelta al portal.

| Comunidad / Ámbito | Plataforma oficial | Patrón de integración habitual observado |
|---|---|---|
| Andalucía | Séneca | Exportación e importación de horarios mediante XML (incluye marcos/jornadas) |
| Comunidad de Madrid | Raíces | Exportación e importación bidireccional XML desde Utilidades - Comunicaciones |
| Castilla-La Mancha | Delphos | Exportación e importación directa desde Generadores Horarios en XML |
| Comunitat Valenciana | Ítaca | Carga inicial y transferencia sincronizada de horarios resueltos |
| Otras regiones | Sauce, Yedra, Plumier, Fenicia, Rayuela, Gestib | Soportan procesos de importación incremental sincronizada en soluciones maduras |

Desde el punto de vista del modelado de dominio, esto implica dos decisiones arquitectónicas tempranas: el núcleo del dominio debe soportar múltiples calendarios o periodos (para cubrir cambios por FCT en FP y versiones del curso) y adaptadores de importación/exportación desacoplados mediante un formato intermedio propio, permitiendo incorporar gradualmente conectores XML autonómicos sin contaminar el Scheduling Engine.

## 2. Análisis de mercado y oportunidades de diferenciación

El mercado español de generadores de horarios combina software de escritorio muy maduro, soluciones abiertas de corte técnico y plataformas web recientes. Conviene matizar el origen de la información comparativa disponible: los precios y diagnósticos detallados recopilados con fecha de actualización del 31 de octubre de 2026 provienen principalmente de una guía comercial publicada por el competidor Wekly, complementada con páginas de precios de terceros; por tanto, las valoraciones sobre usabilidad y carencias de otros proveedores deben tratarse como referencias comerciales y no como auditorías independientes.

| Herramienta | Plataforma | Precio / Licencia (ref. oct. 2026) | Comprobación previa (pre-check) | Fortalezas y limitaciones clave |
|---|---|---|---|---|
| Peñalara GHC | Windows (Mac/Linux con emulador; app web solo consulta/sustituciones) | 97–449 €/año (alta) y 65–297 €/año (renovación) para 10–50 profes. Gratis con licencia corporativa en Madrid, Murcia, CyL y C. Valenciana | Parcial: validación previa y analizador de conjuntos mínimos por profesor o grupo | Muy maduro; integra ~20 plataformas regionales y ~20 privadas. Curva de aprendizaje alta (10–20 h); su analizador no detecta conflictos simultáneos entre múltiples profesores y grupos |
| aSc Horarios | Windows + versión web online (Win/Mac/Linux) | No publicado en su web; prueba ilimitada sin exportación y con marca de agua | Sin datos verificados | Muy extendido (200.000 centros según la fuente); incluye módulo de sustituciones, app móvil y exportación documentada a Séneca |
| FET | Escritorio (open source) | Gratuito / software libre | Sí: avisa de condiciones imposibles antes de generar | Muy flexible y sin coste; exige perfil técnico y ofrece escasa integración/exportación hacia sistemas de gestión escolar |
| HorW | Solo Windows | Pago único por versión anual: 477,95 € (hasta 20 grupos) o 771,98 € (ilimitado); actualización 99,22–136,73 € | Herramienta "Probar horario" aparte y por lotes, con falsos positivos | Exporta a CSV y Séneca (con autorización para concertados). Solo Windows y pausa anual de ventas/actualizaciones en septiembre (5–30) |
| Untis | Sin datos públicos en la fuente | Sin datos públicos | Sin datos públicos | Motor de horarios integrado en la suite Alexia (>1.300 centros citados); incluye gestión de sustituciones |
| Wekly | Navegador web (Win/Mac/Linux) | Gratis durante 2027 | Sí: señala la sesión concreta que no cabe y explica el motivo | UX moderna con rejillas y plantillas; importa CSV/Excel y exporta PDF. Plataforma nueva sin historial completo de curso y sin exportación nativa a Séneca |
| Schedull | Navegador web | Desde 59,99 $ (1.er año); 99,99–399,99 $/año después (moneda/impuestos no detallados) | No consta comprobación previa | Edición drag-and-drop con resaltado de conflictos |
| Additio App | Web, iOS y Android | Sin precio público del módulo generador | Detecta conflictos y muestra alertas | Integrado con cuaderno del profesor; sugiere huecos disponibles |

### Oportunidades claras de diferenciación

El panorama muestra un vacío evidente en el segmento de centros privados, concertados, academias, FP y colegios donde no aplica la licencia pública autonómica gratuita de Peñalara GHC. Frente a las limitaciones detectadas, la propuesta de valor del proyecto debería concentrarse en cuatro palancas:

- **Experiencia web nativa sin instalación ni emulación:** Evitar la dependencia de Windows que penaliza a Peñalara GHC y HorW en equipos macOS o Linux.
- **Explicabilidad previa y multirrecurso:** Superar el límite del análisis aislado por profesor o grupo ofreciendo un diagnóstico interactivo capaz de detectar incompatibilidades cruzadas (profesor + grupo + aula + recurso) antes de lanzar el solver.
- **Control interactivo sin reconstrucción total:** Permitir bloqueos granulares (pinning) y edición manual asistida con alertas inmediatas de impacto sobre la puntuación y los conflictos.
- **Curva de aprendizaje baja con importación gradual:** Sustituir las 10–20 horas de formación típicas de herramientas heredadas por plantillas de tramos, cuadrículas visuales de disponibilidad e importación CSV/Excel en el MVP, dejando los adaptadores XML autonómicos como capa de crecimiento.

## 3. Investigación técnica: modelado matemático y algoritmos

### Formulación estándar (XHSTT) y estructura del problema

En la literatura científica de optimización combinatoria, el High School Timetabling Problem (HSTT) se formaliza mediante cuatro conjuntos básicos: un conjunto finito de franjas horarias $T$, un conjunto de recursos $R$ (profesores, aulas, grupos, estudiantes u otros), un conjunto de eventos o reuniones $M$ (clases con duración definida) y un conjunto de restricciones $C$. El objetivo consiste en asignar tiempos y recursos a cada evento respetando todas las restricciones obligatorias (hard) y minimizando el coste ponderado de las restricciones deseables (soft).

El estándar de facto para expresar estos problemas de forma agnóstica al país es XHSTT (XML for High School Timetabling), adoptado en la tercera competición internacional de horarios (ITC 2011). La especificación de ITC 2011 contempla 15 tipos de restricciones canónicas (el texto consultado detalla las siguientes categorías: assign resource, assign time, split events, distribute split events, spread events, link events, prefer resources, prefer times, avoid split assignments, avoid clashes, avoid unavailable times, limit idle times, cluster busy times y limit busy, quedando truncado el nombre del decimoquinto elemento en la fuente). Este catálogo sirve como excelente lista de control para auditar la expresividad de tu propio modelo de dominio.

La función de coste clásica de XHSTT calcula la violación de cada restricción $C$ sobre un recurso $R$ a partir de una desviación $D(C,R)$ multiplicada por un peso $\lambda_C$ y una función de coste $f_C$:

$$V(C, R) = \lambda_C \cdot f_C(D(C, R))$$

Este esquema formaliza directamente las ponderaciones y prioridades configurables que el producto requiere para las soft constraints.

### Comparativa de paradigmas algorítmicos

No existe un único algoritmo ganador para todas las fases del ciclo de vida de un horario escolar. La literatura revisada sobre XHSTT e ITC 2011 distingue claramente entre la eficacia para demostrar optimalidad o infactibilidad y la eficacia para optimizar instancias grandes bajo límite de tiempo.

| Estrategia / Algoritmo | Papel principal en HSTT | Fortalezas | Debilidades / Riesgos | Evidencia en literatura / ITC 2011 |
|---|---|---|---|---|
| Backtracking / CSP básico | Construcción inicial y subproblemas pequeños | Sencillo de implementar y depurar | Explosión combinatoria en instancias reales sin poda ni heurísticas avanzadas | Superado por CP moderno con propagación y lazy clause generation |
| Integer Linear Programming (ILP / MIP) | Modelos exactos, cotas inferiores y matheurísticas | Garantiza optimalidad y genera cotas inferiores (lower bounds) | Primera formulación IP para XHSTT tardó hasta 2014; escala peor en restricciones lógicas y grandes instancias | Usado en flujos multimercancía (Dorneles et al.) y preprocesamiento/reparación local |
| Constraint Programming (CP) / CP-SAT | Búsqueda de factibilidad, restricciones globales y diagnóstico | Muy expresivo con restricciones lógicas (alldifferent, count); CP-SAT combina lazy clause generation con relajaciones LP | El rendimiento puede degradarse en funciones objetivo soft muy acopladas si no se descompone | CP-SAT (OR-Tools) destaca en problemas combinatorios con lógica fuerte |
| Simulated Annealing (SA) / ILS | Mejora iterativa sobre soluciones iniciales | Excelente rendimiento como algoritmo anytime bajo límite de tiempo; escapa de óptimos locales | No garantiza optimalidad ni prueba por sí solo infactibilidad | Núcleo de GOAL (1.er clasificado global en ITC 2011: KHE + SA + Iterated Local Search) |
| Adaptive Large Neighborhood Search (ALNS) | Reconstrucción parcial y reparación de vecindarios grandes | Muy eficaz cuando existen fuertes acoplamientos entre clases y recursos | Exige diseñar cuidadosamente operadores de destrucción y reparación | Núcleo de Lectio (2.º clasificado en ITC 2011) |
| Hiperheurísticas de selección | Orquestación dinámica de múltiples heurísticas de bajo nivel | Buena generalización entre centros con reglas muy distintas | Mayor complejidad de ajuste y arquitectura | HySTT (ITC 2011) e hiperheurística con adaptive great deluge (2.ª mejor en estudios posteriores) |
| Tabu Search / Local Search | Refinamiento rápido y reparación interactiva | Evaluaciones incrementales muy veloces en vecindarios pequeños | Sensible a la calidad de la solución inicial y al diseño de movimientos | Base estándar en motores de optimización operativa y replanificación |
| Genetic Algorithms (GA) / NSGA-II | Exploración global o aproximación de frentes de Pareto | Permite modelar múltiples objetivos en conflicto (p. ej., calidad vs. perturbación) sin pesos fijos | Convergencia lenta y menor precisión fina en restricciones duras muy densas frente a búsqueda local híbrida | Estudiado en literatura multiobjetivo y recuperación de horarios |

### Estrategia de optimización multiobjetivo y puntuación

En lugar de una optimización de Pareto pura (computacionalmente costosa y difícil de interpretar por una jefatura de estudios), el estándar práctico en motores industriales de planificación escolar es el score lexicográfico jerárquico (HardSoftScore, HardMediumSoftScore o BendableScore) usando enteros, nunca números en coma flotante para evitar errores de redondeo. En este esquema, el nivel Hard penaliza violaciones obligatorias (choques de profesor, grupo o aula, capacidad, disponibilidad dura y clases bloqueadas), de modo que ninguna mejora inferior pueda compensar un horario inválido (Hard < 0). El nivel Medium (opcional y muy recomendable) captura carga lectiva incompleta o penalizaciones de perturbación severa, permitiendo devolver soluciones parciales útiles cuando el problema está sobrerrestringido. Por último, el nivel Soft pondera preferencias configurables como huecos, equilibrio diario, desplazamientos entre aulas, preferencias docentes y cambios mínimos respecto a la versión previa.

### Vacío de evidencia en comparativas directas

Conviene dejar constancia explícita de una limitación en la evidencia disponible: no se ha localizado un benchmark académico independiente que compare en igualdad de condiciones (mismo hardware, mismo límite de tiempo y las mismas instancias XHSTT) a Google OR-Tools CP-SAT frente a Timefold Solver. Las afirmaciones sobre superioridad de rendimiento entre ambos suelen provenir de experiencias individuales en foros o de blogs de proveedores. Por ello, el diseño arquitectónico debe encapsular el motor tras una interfaz propia para ejecutar una comparativa reproducible antes de comprometer la plataforma entera.

## 4. Comparativa de motores y librerías de resolución en Java

Dado que la arquitectura propuesta utiliza Java y Spring Boot, el ecosistema JVM ofrece cuatro alternativas principales de código abierto con perfiles muy distintos:

| Motor / Librería | Versión / Estado (ref. dic. 2026) | Licencia | Paradigma principal | Puntos fuertes para este proyecto | Matices y riesgos |
|---|---|---|---|---|---|
| Timefold Solver | 1.x (Java 17+/Spring Boot 3) y 2.0 (previsto abr. 2026; docs 2.9.0) | Open Core: Community (Apache 2.0) / Enterprise (propietaria) | Heurísticas de construcción + Búsqueda local con Constraint Streams | 100 % Java/Kotlin nativo; fork activo de OptaPlanner (EOL en Red Hat); API de pinning, SolverManager y benchmarker integrados | En Community faltan funciones clave de Enterprise: multihilo, nearby selection, partitioned search y ScoreAnalysis |
| Google OR-Tools (CP-SAT) | com.google.ortools:ortools-java 9.15.6755 | Open source | CP-SAT (lazy clause generation + relajación LP) | Muy potente en restricciones lógicas y comprobación exacta de infactibilidad; soporte en Java vía biblioteca oficial | Requiere modelar variables enteras/booleanas de bajo nivel; los binarios nativos exigen cuidar el empaquetado Docker |
| Choco-solver | 6.0.5 (18 dic. 2026) | BSD-3-Clause | Constraint Programming puro en Java | Motor basado en explicaciones nativo (conflict-based back jumping, dynamic backtracking, path repair); sin dependencias nativas | Menos orientado a optimización soft masiva bajo tiempo estricto que metaheurísticas especializadas |
| JaCoP | 4.7.0 en Maven Central | Open source (opción comercial) | Constraint Programming puro en Java | Amplio catálogo de restricciones globales y soporte para FlatZinc/MiniZinc para comparar modelos | Mantenimiento concentrado en dos desarrolladores; comunidad mucho menor que OR-Tools o Timefold |

### Implicación clave del fork de Timefold y su modelo Open Core

OptaPlanner quedó marcado como End of Life bajo Red Hat tras el fork impulsado por su creador Geoffrey De Smet en abril/mayo de 2023. Para un proyecto nuevo en 2026 no tiene sentido depender de OptaPlanner; si se elige esta familia, debe usarse Timefold Solver (adoptando la serie 2.x que elimina APIs obsoletas y simplifica las variables sombra).

No obstante, existe una limitación importante al consultar la documentación de Timefold: la API de ScoreAnalysis (representación serializable en JSON que desglosa qué restricciones se rompen y qué entidades las provocan) es exclusiva de Timefold Solver Enterprise Edition. Si se adopta la edición Community (Apache 2.0), el equipo deberá construir su propio módulo ligero de explicabilidad aprovechando las justificaciones y ConstraintMatchTotal cuando proceda, o bien combinar un motor de búsqueda con un módulo independiente de diagnóstico basado en CP/CP-SAT.

## 5. Explicabilidad y resolución incremental ante cambios

Uno de los pilares diferenciadores del proyecto es que el sistema no actúe como una caja negra que devuelve únicamente un mensaje de "horario imposible". La investigación académica aporta mecanismos concretos para cubrir ambos requisitos: explicar conflictos y reparar horarios publicados con el mínimo trastorno.

### Explicabilidad formal de infactibilidades

Cuando un conjunto de restricciones obligatorias $F$ no admite solución, tres conceptos formales permiten construir diagnósticos útiles. Un MUS (Minimal Unsatisfiable Subset) es un subconjunto irreducible $U \subseteq F$ que sigue siendo infactible, pero al retirar cualquiera de sus restricciones individuales pasa a ser factible: en lugar de volcar cientos de reglas, señala las 3 o 4 exactas que colisionan (por ejemplo, disponibilidad reducida de un profesor, un desdoble obligatorio y un aula de laboratorio única). Complementariamente, un MCS (Minimal Correction Subset) identifica un conjunto mínimo de restricciones $M \subseteq F$ cuya relajación devuelve la factibilidad ($F \setminus M$ es satisfacible), respondiendo a "¿qué debería cambiar para que el horario encaje?". Algoritmos como QuickXplain calculan un MUS de forma constructiva y eficiente mediante búsqueda dicotómica (acotada logarítmicamente respecto al tamaño del conflicto), y trabajos recientes de CP (CP 2026) extienden esta idea hacia explicaciones paso a paso que imitan el razonamiento humano.

En tu arquitectura, una solución realista consiste en aplicar dos capas de explicabilidad: una capa rápida de pre-validación determinista (recuento de horas de profesores frente a huecos disponibles, capacidad máxima de aulas por especialidad y colisiones entre clases bloqueadas) antes de invocar al solver, y una capa de diagnóstico MUS/QuickXplain (apoyada en CP-SAT o Choco-solver) solo cuando la fase de construcción falla o el usuario solicita diagnosticar una sesión concreta. Para horarios ya generados que sí son factibles, basta un desglose estructurado por restricción, peso, penalización y entidades afectadas, traducido mediante plantillas legibles en español.

### Estabilidad y resolución incremental (Minimal Perturbation Problem)

En el día a día de un instituto (una baja médica, una nueva aula no disponible o el cambio de una optativa en octubre), regenerar un horario entero desde cero resulta inaceptable. En la literatura, este escenario se formaliza como Minimal Perturbation Problem (MPP): dada una solución inicial $\alpha$, un problema original $\Theta$ y una versión modificada $\Theta'$, encontrar una solución válida para $\Theta'$ que minimice la distancia o coste ponderado de cambios respecto a $\alpha$.

En la práctica del motor, el MPP se articula mediante tres mecanismos complementarios:

- **Bloqueo selectivo (pinning):** Fijar tanto bloques completos (por ejemplo, todo el turno de mañana o las clases ya consolidadas de un grupo) como sesiones individuales para acotar el espacio de búsqueda y respetar acuerdos previos.
- **Penalización de perturbación como objetivo soft (o medium):** Asignar un coste por cada evento cuyo día, franja horaria o aula cambie respecto a la versión publicada, con opción de ponderarlo por impacto.
- **Arranque en caliente (warm-start):** Cargar la versión vigente como punto de partida de la búsqueda local o reparación por vecindarios grandes, acelerando la obtención de soluciones reparadas.

## 6. Datasets de benchmark y plan de validación técnica

Para cumplir el principio de que las decisiones algorítmicas se justifiquen con evidencia y no por preferencias tecnológicas, el repositorio público XHSTT-ITC2011 (Universidad de Twente) ofrece un banco de pruebas realista con instancias de múltiples países, incluyendo una instancia específica de un instituto español.

| Instancia (archivo) | País | Franjas (Times) | Profesores | Aulas | Clases / Grupos | Eventos | Duración total | Interés para el proyecto |
|---|---|---|---|---|---|---|---|---|
| Instance1 (ITC2011) | Brasil | 25 | 8 | — | 3 | 21 | 75 | Pruebas unitarias / smoke tests rápidos |
| Instance4 (ITC2011) | Brasil | 25 | 23 | — | 12 | 127 | 300 | Colegio pequeño sin restricción de aulas |
| ArtificialSchool (ITC2011) | Finlandia | 20 | 22 | 12 | 13 | 169 | 200 | Prueba rápida con aulas y restricciones mixtas |
| Spanish school (hidden) | España | 35 | 66 | 4 | 21 | 225 | 439 | Prioritaria: estructura real de centro español |
| FinlandSecondarySchool2 (hidden) | Finlandia | 40 | 22 | 21 | 36 | 469 | 566 | Instituto mediano con asignación densa de aulas |
| Kottenpark2003 (ITC2011) | Países Bajos | 38 | 75 | 41 | 18 | 1.156 | 1.203 | Prueba de escalabilidad media-alta con alumnos |
| StPaul (ITC2011) | Inglaterra | 27 | 68 | 67 | 67 | 1.227 | 1.227 | Gran número de grupos y aulas simultáneas |
| GEPRO (ITC2011) | Países Bajos | 44 | 132 | 80 | 44 | 2.675 | 2.675 | Prueba de estrés extrema (centro muy grande) |

El archivo XHSTT-ITC2011 reúne 18 instancias públicas y XHSTT-ITC2011-hidden aporta otras 18 empleadas en las rondas 2 y 3 de la competición, junto con soluciones de referencia para contrastar la calidad frente a algoritmos publicados. Para evaluar estabilidad ante cambios, el dataset académico MPP-ITC2019 aporta una referencia metodológica, aunque enfocada en horarios universitarios.

### Protocolo experimental recomendado

- **Suite escalonada:** Combinar 6–8 instancias de XHSTT (incluyendo Spanish school) con un generador sintético propio parametrizado por tamaño (academia de 10 profesores, colegio/IES medio de 40–60 y gran instituto con FP de 100–130), incorporando explícitamente guardias, desdobles, optativas y bloqueos.
- **Protocolo temporal anytime:** Ejecutar cada candidato (Timefold Community vs. OR-Tools CP-SAT) con múltiples semillas aleatorias bajo límites estrictos (10 s para reparación rápida, 60 s para iteración interactiva y 300 s para generación final), registrando la evolución de la mejor puntuación respecto al tiempo.
- **Métricas clave:** Tasa de factibilidad (Hard == 0), tiempo hasta la primera solución factible (time-to-feasible), puntuación soft normalizada, memoria pico en JVM/proceso nativo, porcentaje de eventos perturbados en pruebas MPP y tiempo de extracción del MUS en casos sintéticos deliberadamente infactibles.
- **Verificador independiente:** Construir un validador desacoplado de las librerías de optimización (Java puro) que certifique desde cero que una solución devuelta por cualquier motor cumple todas las hard constraints y reproduce exactamente el desglose soft.

## 7. Revisión de la arquitectura propuesta y decisiones de frontend y testing

La arquitectura inicial planteada (Scheduling Engine en Java puro + Backend Spring Boot + PostgreSQL + React/TypeScript + API REST + Docker) es coherente y robusta, aunque la investigación sugiere refinar tres aspectos clave antes de iniciar el MVP.

### Backend desacoplado y ejecución asíncrona

El Scheduling Engine debe residir en un módulo Maven/Gradle independiente (scheduling-engine-core) sin ninguna dependencia de Spring Boot, JPA ni Jackson, definiendo contratos propios de entrada (TimetableProblem), salida (TimetableSolution), progreso (SolverProgress), explicación (ConflictExplanation) y verificador independiente. Esta separación permite probar dos implementaciones de motor tras el mismo contrato (adaptador Timefold y adaptador OR-Tools CP-SAT) y empaquetarlo eventualmente como worker escalable en Docker.

Dado que la generación puede tardar entre segundos y minutos y el usuario necesita seguir el progreso, ver soluciones parciales y cancelar en cualquier momento, las peticiones HTTP síncronas no son adecuadas. La arquitectura debe gestionar los trabajos en segundo plano mediante un gestor de sesiones asíncronas con identificador de ejecución, canal de eventos (Server-Sent Events suele ser suficiente para el flujo unidireccional de progreso del servidor al cliente, reservando WebSocket si se añade colaboración multiusuario; la documentación técnica consultada no aporta benchmarks específicos en Spring Boot entre ambos) y un endpoint explícito de cancelación cooperativa que conserve la mejor solución hallada hasta ese instante.

### Librerías React para el Visual Timetable Editor

Una decisión crítica en el frontend es no confundir un calendario de eventos temporales con una cuadrícula de horarios escolares. Los centros educativos trabajan sobre un eje discreto de días (lunes–viernes) por franjas (1.ª–6.ª hora, con recreos), sin problemas de zonas horarias ni años bisiestos, pero con altísima densidad visual y edición drag-and-drop masiva.

| Opción en React | Versión / Licencia (ref. dic. 2026) | Soporte de vistas de recursos y drag-and-drop | Adecuación al editor escolar |
|---|---|---|---|
| dnd-kit + cuadrícula CSS Grid/Tabla propia | @dnd-kit/core (~12 KB gzipped; 47,7 M descargas/semana) | Control total sobre ranuras, colisiones, vista previa de conflictos, bloqueos y accesibilidad por teclado | Muy alta (recomendada): ligera, 60 fps con cientos de elementos mediante virtualización y sin licencias adicionales por vistas de recursos |
| FullCalendar | v7.2.0 (17 dic. 2026); MIT core / Premium desde 480 $ (1–10 devs) | Drag-and-drop en core MIT; vistas verticales de recursos y timeline solo en Premium (o AGPLv3 si todo el backend es open source) | Media: excelente para calendarios clásicos, pero introduce fricción económica y de estilos para matrices escolares densas |
| react-big-calendar | v1.20.0 (jun. 2026); MIT | Incluye prop resources y addon comunitario de drag-and-drop; requiere localizador externo (date-fns, dayjs, etc.) | Media: útil para calendarios MIT estándar, pero exige personalización CSS extensa |
| Schedule-X | MIT core / Premium para algunos plugins | Diseño moderno, TypeScript-first y modo oscuro; redimensionado, drag-to-create y Resource Scheduler en Premium | Media-baja para el editor principal por las limitaciones de la capa gratuita en recursos |
| MUI X Scheduler | v9.0.0-beta.18 (18 dic. 2026); MIT core / Premium 599 $/dev/año | Beta; las vistas agrupadas por recurso y deshacer/rehacer figuran como planificadas, aún no disponibles | Baja hoy por su estado beta y ausencia de funciones clave |

Construir la cuadrícula semanal a medida con dnd-kit (apoyándose en un estado inmutable con historial undo/redo en frontend) proporciona el mayor grado de control sobre la experiencia que el producto define como ventaja competitiva: sombreado inmediato de casillas válidas e inválidas durante el arrastre, insignias de bloqueo, vista simultánea por profesor/grupo/aula e integración natural con explicaciones de conflictos. Conviene verificar la compatibilidad exacta con la versión de React elegida, dado que la última publicación registrada para @dnd-kit/core en el índice consultado data de diciembre de 2024.

### Estrategia de testing avanzado y hoja de ruta del MVP

Además de las pruebas unitarias e integración habituales en Spring Boot, incorporar Property-Based Testing con jqwik (motor alternativo sobre JUnit 5) aporta un valor desproporcionado en un motor combinatorio: permite generar cientos de micro-escenarios aleatorios y verificar invariantes universales ("toda solución válida carece de solapes", "las sesiones bloqueadas nunca se mueven", "el verificador independiente coincide exactamente con el score del motor"). Conviene complementar estas pruebas con una suite de regresión rápida de benchmarks (instancias pequeñas de XHSTT y casos sintéticos infactibles) en integración continua.

Para ejecutar el proyecto de forma realista sin dispersar el esfuerzo, se recomienda una secuencia en dos fases:

1. **MVP funcional (núcleo de producto y evidencia algorítmica):** Módulo scheduling-engine-core con verificador independiente y prototipo comparativo (Timefold Community vs. OR-Tools CP-SAT) sobre Spanish school y datasets sintéticos; backend Spring Boot + PostgreSQL con importación CSV/Excel y ejecución asíncrona cancelable; frontend React + TypeScript con cuadrícula dnd-kit, vistas por profesor/grupo/aula, pre-validación básica de conflictos, pinning individual, regeneración parcial y exportación PDF/Excel.
2. **Iteración de madurez y diferenciación comercial:** Motor de explicación formal de infactibilidades (MUS/QuickXplain) traducido a recomendaciones de relajación en español; optimización MPP avanzada con ponderación de perturbación; calendario multiperiodo para módulos de FP/FCT y gestión de guardias/sustituciones; y conectores XML autonómicos empezando por los sistemas de mayor demanda (Séneca, Raíces, Ítaca o Delphos).

## Erratas (revisión del 29-12-2026)

El texto anterior se conserva tal cual. Estas correcciones se contrastaron con fuentes primarias.

| Dónde | Dice | Corrección | Fuente |
|---|---|---|---|
| §XHSTT, tipos de restricción | «quedando truncado el nombre del decimoquinto elemento» | El 15.º tipo de ITC 2011 es **Limit Workload**. Orden: Assign Resource, Assign Time, Split Events, Distribute Split Events, Prefer Resources, Prefer Times, Avoid Split Assignments, Spread Events, Link Events, Avoid Clashes, Avoid Unavailable Times, Limit Idle Times, Cluster Busy Times, Limit Busy Times, Limit Workload. Versiones posteriores de XHSTT añaden Order Events (16 tipos). | [XHSTT Constraints](https://www.utwente.nl/en/eemcs/dmmp/hstt/documentation/Constraints.html) |
| Tabla de algoritmos, ALNS | «Lectio (2.º clasificado en ITC 2011)» | En la clasificación final de ITC 2011, 1.º GOAL, 2.º HySST, 3.º Lectio. | [Timetabling at High Schools (DTU)](https://backend.orbit.dtu.dk/ws/files/99520418/Timetabling_at_High_Schools.pdf) |
| Tabla de algoritmos, hiperheurísticas | «HySTT» | El equipo es **HySST**. | ídem |
| Tabla de motores, Timefold | «2.0 (previsto abr. 2026)» | Timefold Solver 2 se publicó el 22-04-2026. | [Anuncio de Timefold Solver 2](https://www.optaplanner.io/blog/2026/04/22/TimefoldSolver-2-released) |
| §Diagnóstico de infactibilidad | QuickXplain «acotada logarítmicamente respecto al tamaño del conflicto» | Para n restricciones y un conflicto mínimo de tamaño k, QuickXplain hace entre log₂(n/k)+2k y 2k·log₂(n/k)+2k comprobaciones: logarítmico en n/k y lineal en k. | [Junker, AAAI 2004, tabla 4](https://cdn.aaai.org/AAAI/2004/AAAI04-027.pdf) |
| §Banco de pruebas | la instancia española figura en «el repositorio público XHSTT-ITC2011» | La instancia española está en **XHSTT-ITC2011-hidden**, no entre las 18 públicas (la tabla de instancias ya la marca como *hidden*). | [XHSTT-ITC2011-hidden](https://www.utwente.nl/en/eemcs/dmmp/hstt/archives/XHSTT-ITC2011-hidden/) |
| Tabla de UI, FullCalendar | «v7.2.0 (17 dic. 2026)» | Publicada el 16-12-2026. | [fullcalendar.io](https://fullcalendar.io/) |

Confirmado sin cambios: ScoreAnalysis es exclusiva de Timefold Enterprise ([Commercial editions](https://docs.timefold.ai/timefold-solver/latest/commercial-editions/commercial-editions)); todas las cifras de la tabla de instancias, incluida Spanish school (35 / 66 / 4 / 21 / 225 / 439, [SpainSchool](https://www.utwente.nl/en/eemcs/dmmp/hstt/datasets/Spain/SpainSchool/)); 18 instancias públicas y 18 *hidden*.

Sin verificar: la fecha de *End of Life* de OptaPlanner (el fork de 2023 sí consta); Choco 6.0.5 del 18-12-2026 (solo se encontró 6.0.2); que GOAL combine KHE, recocido simulado e Iterated Local Search; que la primera formulación IP para XHSTT sea de 2014.
