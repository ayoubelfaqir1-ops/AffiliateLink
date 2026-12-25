pipeline {
    agent any

    environment {
        IMAGE_NAME = 'affiliatelink'
    }

    stages {
        stage('Unit & Security Tests') {
            steps {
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
    }

    post {
        success {
            echo "Pipeline succeeded: built ${IMAGE_NAME}:${BUILD_NUMBER} and ${IMAGE_NAME}:latest"
        }
        failure {
            echo 'Pipeline failed. Check the stage logs and JUnit test report.'
        }
    }
}
