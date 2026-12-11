pipeline {
    agent { label 'maven' }

    environment {
        // Configuración común
        MAVEN_OPTS = '-Dmaven.repo.local=.m2/repository'
        // Selenium (solo si el perfil está levantado)
        SELENIUM_REMOTE_URL = 'http://selenium:4444'
        // SonarQube (credencial 'sonarqube-token' debe existir en Jenkins)
        SONAR_TOKEN = credentials('sonarqube-token')
    }

    options {
        // Limpieza de workspace al inicio
        cleanWs()
        // Timeout global de 60 min
        timeout(time: 60, unit: 'MINUTES')
        // Retener solo los últimos 10 builds con artefactos
        buildDiscarder(logRotator(numToKeepStr: '10', artifactNumToKeepStr: '5'))
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Dependencies') {
            steps {
                sh '''
                    mvn -B dependency:go-offline \
                        -DskipTests \
                        -Dmaven.repo.local=.m2/repository
                '''
            }
        }

        stage('Compile') {
            steps {
                sh 'mvn -B compile -Dmaven.repo.local=.m2/repository'
            }
        }

        stage('Unit Tests') {
            steps {
                sh '''
                    mvn -B test \
                        -Dmaven.repo.local=.m2/repository \
                        -Dsurefire.useFile=false
                '''
            }
            post {
                always {
                    // Publicar reportes JUnit (requiere plugin junit en Jenkins)
                    junit allowEmptyResults: true,
                          testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Package') {
            steps {
                sh 'mvn -B package -DskipTests -Dmaven.repo.local=.m2/repository'
            }
            post {
                success {
                    // Archivar artefactos (JAR/WAR)
                    archiveArtifacts artifacts: 'target/*.jar, target/*.war',
                                       fingerprint: true,
                                       allowEmptyArchive: true
                }
            }
        }

        // ============================================================
        // Stages opcionales: solo se ejecutan si el servicio existe
        // ============================================================

        stage('Browser Tests (Selenium)') {
            // Ejecutar solo si Selenium está accesible en la red
            when {
                expression {
                    return sh(
                        script: 'curl -sf http://selenium:4444/status >/dev/null 2>&1; echo $?',
                        returnStatus: true
                    ) == 0
                }
            }
            steps {
                sh '''
                    mvn -B verify -Pe2e \
                        -Dselenium.remote.url=${SELENIUM_REMOTE_URL} \
                        -Dmaven.repo.local=.m2/repository
                '''
            }
            post {
                always {
                    junit allowEmptyResults: true,
                          testResults: 'target/failsafe-reports/*.xml'
                }
            }
        }

        stage('SonarQube Analysis') {
            // Ejecutar solo si SonarQube está accesible
            when {
                expression {
                    return sh(
                        script: 'curl -sf http://sonarqube:9000/api/system/status | grep -q UP; echo $?',
                        returnStatus: true
                    ) == 0
                }
            }
            environment {
                // Inyectado por withSonarQubeEnv
                SONAR_HOST_URL = 'http://sonarqube:9000'
            }
            steps {
                withSonarQubeEnv('SonarQube') {
                    sh '''
                        mvn -B sonar:sonar \
                            -Dsonar.projectKey=${JOB_NAME} \
                            -Dsonar.projectName="${JOB_NAME}" \
                            -Dsonar.java.binaries=target/classes \
                            -Dmaven.repo.local=.m2/repository
                    '''
                }
            }
        }

        stage('Quality Gate') {
            when {
                expression {
                    return sh(
                        script: 'curl -sf http://sonarqube:9000/api/system/status | grep -q UP; echo $?',
                        returnStatus: true
                    ) == 0
                }
            }
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Docker Build & Push') {
            // Solo si hay Dockerfile en el repo y credenciales configuradas
            when {
                anyOf {
                    fileExists 'Dockerfile'
                    fileExists 'docker/Dockerfile'
                }
            }
            steps {
                script {
                    // Requiere credencial 'dockerhub-creds' (username/password) en Jenkins
                    withCredentials([usernamePassword(credentialsId: 'dockerhub-creds',
                                                    usernameVariable: 'DOCKER_USER',
                                                    passwordVariable: 'DOCKER_PASS')]) {
                        sh '''
                            docker build -t ${DOCKER_USER}/${JOB_NAME}:${BUILD_NUMBER} .
                            echo "${DOCKER_PASS}" | docker login -u "${DOCKER_USER}" --password-stdin
                            docker push ${DOCKER_USER}/${JOB_NAME}:${BUILD_NUMBER}
                        '''
                    }
                }
            }
        }
    }

    post {
        always {
            // Limpiar imágenes Docker locales si se construyó
            cleanWs()
        }
        success {
            echo '✅ Pipeline completado con éxito'
        }
        failure {
            echo '❌ Pipeline falló'
        }
        unstable {
            echo '⚠️ Pipeline inestable (tests fallidos o quality gate no pasado)'
        }
    }
}