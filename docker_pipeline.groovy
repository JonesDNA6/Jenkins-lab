pipeline {
    agent { label 'docker' }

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

        stage('Docker Info') {
            steps {
                sh '''
                    docker version
                    docker compose version
                '''
            }
        }

        stage('Validate Compose') {
            when {
                fileExists 'docker-compose.yml'
            }
            steps {
                sh 'docker compose config --quiet'
            }
        }

        stage('Build Image') {
            when {
                fileExists 'Dockerfile'
            }
            steps {
                script {
                    def imageName = env.JOB_NAME.toLowerCase().replaceAll('[^a-z0-9-_]', '-')
                    sh "docker build -t ${imageName}:${env.BUILD_NUMBER} ."
                }
            }
        }
    }

    post {
        always {
            cleanWs()
        }
        success {
            echo '✅ Docker pipeline completado con éxito'
        }
        failure {
            echo '❌ Docker pipeline falló'
        }
    }
}
