pipeline {
    agent { label 'node' }

    environment {
        // Carpeta local para dependencias de npm sin persistencia global pesada
        NPM_CONFIG_CACHE = "${WORKSPACE}/.npm"
    }

    options {
        cleanWs()
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '10'))
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Environment Info') {
            steps {
                sh '''
                    node -v
                    npm -v
                '''
            }
        }

        stage('Install Dependencies') {
            steps {
                sh 'npm ci'
            }
        }

        stage('Lint & Static Analysis') {
            when {
                expression {
                    // Solo ejecuta si hay script de lint en package.json
                    return readFile('package.json').contains('"lint"')
                }
            }
            steps {
                sh 'npm run lint'
            }
        }

        stage('Unit Tests') {
            steps {
                // Ejecuta tests y genera JUnit XML si está configurado (ej. jest --ci --reporters=default --reporters=jest-junit)
                sh 'npm test'
            }
            post {
                always {
                    junit allowEmptyResults: true,
                          testResults: 'test-results.xml, junit.xml, coverage/junit.xml'
                }
            }
        }

        stage('Build') {
            when {
                expression {
                    return readFile('package.json').contains('"build"')
                }
            }
            steps {
                sh 'npm run build'
            }
            post {
                success {
                    archiveArtifacts artifacts: 'dist/**, build/**',
                                       allowEmptyArchive: true
                }
            }
        }
    }

    post {
        always {
            cleanWs()
        }
        success {
            echo '✅ Node.js pipeline completado con éxito'
        }
        failure {
            echo '❌ Node.js pipeline falló'
        }
    }
}
