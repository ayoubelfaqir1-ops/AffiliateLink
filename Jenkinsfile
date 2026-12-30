pipeline {
    agent any

    environment {
        IMAGE_NAME = 'affiliatelink'
        DOCKER_BUILDKIT = '1'
    }

    stages {
        stage('Unit & Security Tests') {
            steps {
                sh 'sed -i \'s/\\r$//\' mvnw'
                sh 'chmod +x mvnw'
                sh './mvnw test "-Dtest=!*IntegrationTest,!*RepositoryTest,!ProfileModuleVerificationTest,!AffiliateLinkApplicationTests"'
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: 'target/surefire-reports/TEST-*.xml'
                }
            }
        }

        stage('Build Docker Image') {
            steps {
                sh "docker build -t ${IMAGE_NAME}:${BUILD_NUMBER} -t ${IMAGE_NAME}:latest ."
            }
        }

        stage('Push to Docker Hub') {
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'dockerhub-credentials',
                    usernameVariable: 'DOCKERHUB_USER',
                    passwordVariable: 'DOCKERHUB_TOKEN'
                )]) {
                    sh '''
                        echo "$DOCKERHUB_TOKEN" | docker login -u "$DOCKERHUB_USER" --password-stdin
                        docker tag "${IMAGE_NAME}:${BUILD_NUMBER}" "${DOCKERHUB_USER}/${IMAGE_NAME}:${BUILD_NUMBER}"
                        docker tag "${IMAGE_NAME}:latest" "${DOCKERHUB_USER}/${IMAGE_NAME}:latest"
                        docker push "${DOCKERHUB_USER}/${IMAGE_NAME}:${BUILD_NUMBER}"
                        docker push "${DOCKERHUB_USER}/${IMAGE_NAME}:latest"
                    '''
                }
            }
            post {
                always {
                    sh 'docker logout || true'
                }
            }
        }
    }

    post {
        success {
            echo "Pipeline succeeded: built and pushed ${IMAGE_NAME}:${BUILD_NUMBER} and ${IMAGE_NAME}:latest"
        }
        failure {
            echo 'Pipeline failed. Check the stage logs and JUnit test report.'
        }
    }
}
