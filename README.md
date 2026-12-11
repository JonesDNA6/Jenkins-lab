# Repo Jenkins Lab

Entorno local y reproducible para aprender CI/CD con Jenkins. El stack base incluye un controller configurado como código (**JCasC**) y agentes Docker, Maven y Node; las herramientas adicionales se activan bajo demanda con perfiles de Docker Compose.

> Proyecto creado como lab de Jenkins modernizado a un flujo declarativo con Docker Compose + Jenkins Configuration as Code.

## Qué incluye

- **Jenkins Controller** (LTS JDK 25) con configuración como código (`jenkins-controller/casc/jenkins.yaml`).
- **Agentes inbound permanentes** predefinidos en JCasC: `agent01` (docker), `agent02` (maven), `agent03` (node).
- **Auto-registro de agentes**: cada contenedor agente espera a Jenkins, obtiene su secreto vía API usando credenciales admin inyectadas por entorno, y se conecta. No hay copia manual de secretos.
- **Docker Compose** como interfaz de arranque y configuración.
- **Perfiles opcionales**: `nexus`, `gitlab`, `selenium` y `sonarqube`. Solo se inician cuando se solicitan.

## Requisitos

- Docker Engine o Docker Desktop con Docker Compose v2 (`docker compose`).
- Para ejecutar `scripts/validate.sh`, Docker debe estar en funcionamiento; la primera ejecución descarga las imágenes de las herramientas de validación.
- Puertos disponibles según los servicios que actives: `8080` Jenkins, `50000` agente TCP, `8081` Nexus, `80/443/2222` GitLab, `4444` Selenium y `9000` SonarQube.
- Selenium reserva 2 GB de memoria compartida. SonarQube necesita recursos adicionales y, en Linux, puede requerir `vm.max_map_count` de al menos `524288`.

## Estructura

```text
.
├── .env.example
├── .gitignore
├── docker-compose.yml
├── README.md
├── first_pipeline.groovy
├── node_pipeline.groovy
├── docker_pipeline.groovy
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
3. Para SonarQube, cambia también `SONAR_DB_PASSWORD` por una contraseña local propia.
4. Opcional: `JENKINS_WEB_SOCKET=true` (recomendado) para conectar agentes por WebSocket.

> `.env` está ignorado por Git. No subas credenciales ni tokens al repositorio. Para un entorno real, usa un gestor de secretos en lugar de los valores locales del lab.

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

Para borrar también los volúmenes persistentes (datos de Jenkins, Nexus, GitLab y SonarQube):

```bash
docker compose down -v
```

`down -v` elimina permanentemente los datos persistidos, incluidos los de Jenkins y SonarQube.

## Servicios opcionales

Los perfiles se pueden activar por separado o combinar. Al activar uno, Compose también inicia el stack base de Jenkins.
Los perfiles Selenium y SonarQube usan `--build` para reconstruir Jenkins con los plugins JUnit y SonarQube añadidos al controller. Para activar ambos a la vez, usa `--profile selenium --profile sonarqube`.

### Nexus

```bash
docker compose --profile nexus up -d
```

Nexus: [http://localhost:8081](http://localhost:8081). Contraseña inicial:

```bash
docker compose exec nexus cat /nexus-data/admin.password
```

### GitLab (opcional, pesado en local)

```bash
docker compose --profile gitlab up -d
```

GitLab: [http://localhost](http://localhost). Para uso docente/práctico suele ser mejor GitLab SaaS o un repo remoto.

## Pruebas automatizadas

### Pruebas unitarias con Maven y JUnit

El agente Maven ya incluye Maven. Añade JUnit 5 y Surefire al proyecto que quieras probar y ejecuta `mvn -B verify` desde el pipeline. El plugin JUnit de Jenkins está incluido para publicar los XML generados en `target/surefire-reports/*.xml`.

```groovy
stage('Unit tests') {
  steps {
    sh 'mvn -B verify'
  }
  post {
    always {
      junit 'target/surefire-reports/*.xml'
    }
  }
}
```

### Pruebas de navegador con Selenium

Activa Chrome remoto cuando quieras practicar pruebas end-to-end:

```bash
docker compose --profile selenium up -d --build
```

El agente Maven y Selenium comparten la red de Compose. Configura las pruebas Selenium 4 para usar `http://selenium:4444` como Remote WebDriver. El puerto `4444` también queda publicado en el host para diagnóstico. El contenedor reserva 2 GB de memoria compartida y limita el navegador a una sesión.

Levanta primero la aplicación bajo prueba y espera a que Selenium esté listo en [http://localhost:4444/status](http://localhost:4444/status). El proyecto de aplicación debe leer `SELENIUM_REMOTE_URL` y crear un `RemoteWebDriver`; este repositorio no incluye una aplicación bajo prueba. Ejecuta Selenium después de las pruebas unitarias. Si el proyecto define un perfil Maven `e2e`, la etapa puede ser:

```groovy
stage('Browser tests') {
  environment {
    SELENIUM_REMOTE_URL = 'http://selenium:4444'
  }
  steps {
    sh 'mvn -B verify -Pe2e'
  }
}
```

Para apagar solo Selenium:

```bash
docker compose stop selenium
```

### Análisis de calidad con SonarQube

Inicia SonarQube con PostgreSQL y sus volúmenes persistentes:

```bash
docker compose --profile sonarqube up -d --build
```

Abre [http://localhost:9000](http://localhost:9000), inicia sesión con `admin` / `admin` la primera vez y cambia la contraseña. Crea un token de análisis. En Jenkins, crea una credencial **Secret text** para el token y configura en **Manage Jenkins → System → SonarQube servers** un servidor llamado `SonarQube`, con URL `http://sonarqube:9000` y esa credencial. El plugin de Jenkins ya está incluido.

Ejecuta el análisis después de las pruebas y configura el webhook indicado debajo para que Jenkins pueda recibir el resultado del Quality Gate:

```groovy
stage('SonarQube analysis') {
  steps {
    withSonarQubeEnv('SonarQube') {
      sh 'mvn -B sonar:sonar'
    }
  }
}
stage('Quality Gate') {
  steps {
    timeout(time: 5, unit: 'MINUTES') {
      waitForQualityGate abortPipeline: true
    }
  }
}
```

En SonarQube, configura un webhook a `http://jenkins-server:8080/sonarqube-webhook/` para que `waitForQualityGate` reciba el resultado. La contraseña de PostgreSQL se configura mediante `SONAR_DB_PASSWORD` en `.env`; no uses la contraseña local de ejemplo fuera de este laboratorio.

Para apagar SonarQube y PostgreSQL sin borrar sus datos:

```bash
docker compose stop sonarqube sonarqube-db
```

En Linux, SonarQube puede requerir que el host tenga `vm.max_map_count` configurado al menos en `524288`.

## Ruta de aprendizaje: módulos futuros

Estas herramientas están en la hoja de ruta, pero todavía no están integradas en Compose ni en los pipelines. Se añadirán como prácticas independientes y opcionales:

| Herramienta | Uso previsto | Cómo encaja en el lab |
|---|---|---|
| Ansible | Configuración y automatización de servidores | Ejecutarlo desde un agente o contenedor de herramientas |
| Terraform / OpenTofu | Infraestructura como código con HCL | Elegir uno para empezar; son alternativas muy similares |
| Pulumi | Infraestructura como código con lenguajes de programación | Práctica aparte para comparar enfoques |
| Trivy | Análisis de vulnerabilidades de imágenes y dependencias | Ejecutarlo como paso del pipeline, no como servicio permanente |
| Vault | Gestión de secretos | Servicio opcional; empezar solo con modo de desarrollo |
| OpenTelemetry | Recolección de métricas, logs y trazas | Añadir un Collector y un backend de observabilidad |
| Ray | Cómputo distribuido | Perfil independiente por su consumo de recursos |
| MLflow | Seguimiento de experimentos y modelos de ML | Módulo de ML separado |
| Kyverno | Políticas para recursos Kubernetes | Requiere un clúster local (por ejemplo, kind o k3d); no basta Compose |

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

Comprueba: sintaxis bash del entrypoint, ShellCheck, validez YAML de `docker-compose.yml` y de `jenkins-controller/casc/jenkins.yaml` (yq), parse Groovy de los pipelines, y `docker compose config --quiet`.

## Pipelines de ejemplo

El repositorio incluye varios pipelines declarativos como base:

- `first_pipeline.groovy`: Pipeline básico Maven con tests (JUnit), análisis estático (SonarQube) y pruebas de navegador (Selenium).
- `node_pipeline.groovy`: Pipeline específico para Node.js con linting, unit testing y empaquetado.
- `docker_pipeline.groovy`: Pipeline para agentes Docker que valida Compose y construye imágenes.

Para ejecutar un pipeline de un proyecto en el agente correspondiente, selecciona la etiqueta adecuada en la configuración del Pipeline en Jenkins (`maven`, `node`, o `docker`):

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