# Repo para EIEC - DevOps - UNIR

Stack reproducible de Jenkins para prácticas DevOps/CI. Incluye Jenkins controller configurado por **JCasC**, tres agentes inbound (Docker, Maven, Node) que se auto-registran, y servicios opcionales (Nexus, GitLab) vía Docker Compose.

> Proyecto originalmente creado en 2020; modernizado a un flujo declarativo con Docker Compose + Jenkins Configuration as Code.

## Qué incluye

- **Jenkins Controller** (LTS JDK 25) con configuración como código (`jenkins-controller/casc/jenkins.yaml`).
- **Agentes inbound permanentes** predefinidos en JCasC: `agent01` (docker), `agent02` (maven), `agent03` (node).
- **Auto-registro de agentes**: cada contenedor agente espera a Jenkins, obtiene su secreto vía API usando credenciales admin inyectadas por entorno, y se conecta. No hay copia manual de secretos.
- **Docker Compose** como única interfaz de arranque.
- **Servicios opcionales** por perfiles: `nexus`, `gitlab`.

## Requisitos

- Docker Engine / Docker Desktop con Docker Compose v2 (`docker compose`).
- Puertos libres por defecto: `8080` Jenkins, `50000` agente TCP (opcional con WebSocket), `8081` Nexus, `80/443/2222` GitLab (si se habilita).

## Estructura

```text
.
├── .env.example
├── .gitignore
├── docker-compose.yml
├── README.md
├── first_pipeline.groovy
├── jenkins-controller/
│   ├── Dockerfile
│   ├── plugins.txt
│   └── casc/
│       └── jenkins.yaml
├── jenkins-agent-docker/Dockerfile
├── jenkins-agent-maven/Dockerfile
├── jenkins-agent-node/Dockerfile
└── scripts/
    ├── agent-entrypoint.sh
    └── validate.sh
```

## Configuración

1. Crea tu `.env` local desde la plantilla:
   ```bash
   cp .env.example .env
   ```
2. Edita `.env` y establece al menos:
   - `JENKINS_ADMIN_USER`
   - `JENKINS_ADMIN_PASSWORD` (contraseña fuerte; requerida)
3. Opcional: `JENKINS_WEB_SOCKET=true` (recomendado) para conectar agentes por WebSocket.

> `.env` está ignorado por git. No comitees secretos. Para uso real, inyecta secretos desde un secret manager/CI vault/Docker/K8s secrets.

## Uso rápido

### Levantar Jenkins + agentes

```bash
docker compose up -d --build
```

Esto construye las imágenes, levanta DinD, levanta Jenkins con JCasC, y arranca los 3 agentes. Los agentes se conectan automáticamente.

Accede a Jenkins en [http://localhost:8080](http://localhost:8080) con las credenciales de `.env`.

### Ver estado

```bash
docker compose ps
docker compose logs -f jenkins
docker compose logs -f jenkins-agent-docker jenkins-agent-maven jenkins-agent-node
```

### Parar

```bash
docker compose down
```

Para borrar también volúmenes (datos de Jenkins/Nexus/GitLab):

```bash
docker compose down -v
```

## Servicios opcionales

### Nexus

```bash
docker compose --profile nexus up -d
```

Nexus: [http://localhost:8081](http://localhost:8081). Password inicial:

```bash
docker compose exec nexus cat /nexus-data/admin.password
```

### GitLab (opcional, pesado en local)

```bash
docker compose --profile gitlab up -d
```

GitLab: [http://localhost](http://localhost). Para uso docente/práctico suele ser mejor GitLab SaaS o un repo remoto.

## Cómo funciona el auto-registro

1. `jenkins-controller/casc/jenkins.yaml` define el controller, seguridad, `numExecutors: 0`, y los nodos permanentes `agent01/02/03` con launcher inbound.
2. Cada agente usa `scripts/agent-entrypoint.sh` como entrypoint.
3. El script espera a que Jenkins esté listo, consulta el endpoint JNLP del nodo con las credenciales admin, extrae el secreto del nodo, y lanza `jenkins-agent`.
4. El secreto **no se guarda en el repo**; se obtiene en runtime desde el controller.

> Nota de seguridad: los agentes reciben credenciales admin por entorno para poder leer su secreto JNLP. Esto es aceptable para lab/entorno controlado; para producción, usa un mecanismo de aprovisionamiento dedicado (JCasC con credenciales por agente, Vault, Kubernetes secrets por pod, o agentes efímeros creados por el orchestrator) y evita exponer credenciales admin a workloads de build.

## Validación

El script `scripts/validate.sh` ejecuta las validaciones estáticas del repo (sin construir imágenes). Requiere Docker para los checks de ShellCheck, yq y Groovy:

```bash
bash scripts/validate.sh
```

Comprueba: sintaxis bash del entrypoint, ShellCheck, validez YAML de `docker-compose.yml` y de `jenkins-controller/casc/jenkins.yaml` (yq), parse Groovy de `first_pipeline.groovy`, y `docker compose config --quiet`.

## Pipeline de ejemplo

`first_pipeline.groovy` es un pipeline declarativo mínimo. Para usar agentes por etiqueta:

```groovy
pipeline {
  agent { label 'maven' }
  stages {
    stage('Build') {
      steps { sh 'mvn -v' }
    }
  }
}
```

## Buenas prácticas incluidas

- **Controller sin ejecutores**: `numExecutors: 0`.
- **JCasC**: configuración reproducible y versionable.
- **Secretos fuera de git**: `.env` ignorado, `.env.example` versionado.
- **WebSocket opcional**: reduce dependencia del puerto TCP 50000.
- **Imágenes modernas**: Jenkins LTS JDK 25, agentes inbound JDK 25, Node 22 LTS.

## Advertencias de seguridad

- **Rota secretos expuestos previamente**: versiones antiguas de este repo contenían secretos/tokens hardcodeados en `Makefile`; siguen en el historial git. Rótalos/invalídalos. Si el repo fue público, considera limpieza de historial con `git filter-repo`/BFG coordinada con el equipo.
- **DinD privilegiado**: `docker:dind --privileged` es conveniente para lab, pero riesgoso. Para uso real evalúa Docker socket proxy, BuildKit remoto, Kaniko, Buildah, o agentes efímeros en Kubernetes.
- **Credenciales admin en agentes**: el bootstrap actual las usa para auto-registro; limita este patrón a entornos confiables.
- **Pinea versiones**: para producción, fija tags/digests específicos y actualiza con cadencia controlada.

## Alternativas / evolución recomendada

| Opción | Cuándo usarla | Ventaja | Trade-off |
|---|---|---|---|
| **Este stack (Compose + JCasC + inbound)** | Lab reproducible, equipo pequeño, on-prem simple | Simple, declarativo, sin copia manual de secretos | Agentes estáticos; bootstrap usa cred admin |
| **Compose + JCasC + Vault/secret manager** | Uso interno más serio | Separa secretos de `.env` | Más componentes operativos |
| **Kubernetes + Jenkins Kubernetes Plugin** | Escala/aislamiento real | Agentes efímeros por build, escala a cero | Requiere K8s, RBAC, storage, imágenes |
| **Jenkins en K8s + JCasC + External Secrets** | Producción | GitOps, secretos gestionados, alta reproducibilidad | Complejidad mayor |
| **CI administrado / runners efímeros** | No necesitas Jenkins completo | Menos operación | Menor control/ecosistema Jenkins |

## Migración desde el Makefile antiguo

El `Makefile` fue retirado. Equivalencias:

| Antes | Ahora |
|---|---|
| `make build-agents` | `docker compose build` |
| `make start-jenkins` | `docker compose up -d --build` |
| `make stop-jenkins` | `docker compose down` |
| `make jenkins-password` | usar `JENKINS_ADMIN_USER/PASSWORD` de `.env` |
| `make start-nexus` | `docker compose --profile nexus up -d` |
| `make nexus-password` | `docker compose exec nexus cat /nexus-data/admin.password` |
| `make start-gitlab` | `docker compose --profile gitlab up -d` |
