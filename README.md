# ☁️ Cloud File Storage System

A comprehensive cloud-based file storage application built with Spring Boot, featuring user authentication, file management, folder organization, sharing capabilities, and real-time monitoring.

## 📸 Screenshots

### 1. 🔐 Login Page
![Login](src/main/resources/img/login.png)
*Clean and modern login interface with gradient design*
- Username and password authentication
- Forgot password support
- Responsive design

### 2. 📝 Register Page
![Register](src/main/resources/img/2.png)
*User registration with comprehensive validation*
- Full name, email, phone number
- Password strength requirements
- Terms of service acceptance

### 3. 📊 Dashboard 1 - Overview
![Dashboard 1](src/main/resources/img/3.png)
*Main dashboard with storage statistics*
- Storage usage visualization (5GB limit)
- Quick access to profile
- Recent activity overview

### 4. 📁 Dashboard 2 - File Management
![Dashboard 2](src/main/resources/img/4.png)
*Comprehensive file and folder management*
- Hierarchical folder structure
- File upload with progress tracking
- Bulk operations (select, share, delete)
- Real-time auto-refresh

### 5. 👤 Profile Page
![Profile](src/main/resources/img/5.png)
*User profile management with storage analytics*
- Profile picture upload
- Account information management
- Detailed storage usage statistics
- Account settings

## ✨ Features

### 🔐 **Authentication & Security**
- 🛡️ Spring Security integration
- 🔐 BCrypt password encryption
- 📱 Session management
- 🚫 CSRF protection
- 🌐 CORS configuration

### 📁 **File Management**
- 📤 File upload (single & chunked)
- 📥 File download
- 🗑️ File deletion
- 📊 File metadata tracking
- 🔄 Real-time status updates

### 🗂️ **Folder Organization**
- 📁 Hierarchical folder structure
- ➕ Create/rename/delete folders
- 📍 Breadcrumb navigation
- 🔍 Folder-based file organization

### 🔗 **Sharing Capabilities**
- 🔗 Public share links
- 📦 Multiple file ZIP sharing
- ⏰ Time-limited sharing
- 🔒 Secure token-based access

### 📈 **Monitoring & Analytics**
- 📊 Prometheus metrics
- 📈 Storage usage tracking
- 🔄 Real-time updates
- 📋 Activity logging

### ⚡ **Performance Features**
- 🚀 Chunked file uploads
- 🔀 Distributed locking (Redis)
- 📦 Dead letter queue for retries
- ⏱️ Async processing

## 🛠️ Technology Stack

### **Backend**
- 🟢 **Spring Boot 3.2.4** - Main framework
- ☕ **Java 17** - Programming language
- 🗄️ **Spring Data JPA** - Database layer
- 🐘 **H2 Database** - Development storage
- 🔴 **Redis** - Caching & locking
- 🛡️ **Spring Security** - Authentication
- 📊 **Micrometer** - Metrics collection

### **Frontend**
- 🎨 **HTML5** - Semantic markup
- 💅 **CSS3** - Modern styling
- 📱 **Responsive Design** - Mobile-friendly
- ⚡ **JavaScript ES6+** - Dynamic functionality
- 🎯 **Vanilla JS** - No framework dependencies

### **Build & Deployment**
- 🔨 **Maven** - Build tool
- 🐳 **Docker Ready** - Containerization
- 📊 **Prometheus** - Monitoring
- 🔄 **CI/CD Ready** - Automation

## 🚀 Quick Start

### **Prerequisites**
- ☕ **Java 17+** - Runtime environment
- 🔨 **Maven 3.6+** - Build tool
- 🗄️ **H2/PostgreSQL/MySQL** - Database
- 🔴 **Redis** (Optional) - For distributed features

### **Installation Steps**

#### 1️⃣ **Clone the Repository**
```bash
git clone https://github.com/your-username/cloud-file-storage.git
cd cloud-file-storage
```

#### 2️⃣ **Configure Database**
```bash
# For development (H2 - default)
# No configuration needed - uses embedded H2

# For production (PostgreSQL)
# Edit src/main/resources/application.properties:
spring.datasource.url=jdbc:postgresql://localhost:5432/filedb
spring.datasource.username=postgres
spring.datasource.password=your_password
spring.datasource.driver-class-name=org.postgresql.Driver
```

#### 3️⃣ **Configure Redis (Optional)**
```bash
# Edit src/main/resources/application.properties:
spring.redis.host=localhost
spring.redis.port=6379
```

#### 4️⃣ **Build the Application**
```bash
# Clean and compile
mvn clean compile

# Run tests
mvn test

# Package application
mvn clean package
```

#### 5️⃣ **Run the Application**
```bash
# Option 1: Using Maven
mvn spring-boot:run

# Option 2: Using JAR file
java -jar target/spring-boot-application-1.0.0.jar

# Option 3: With custom profile
mvn spring-boot:run -Dspring-boot.run.profiles=prod
```

#### 6️⃣ **Access the Application**
```
🌐 Application URL: http://localhost:8080
📊 H2 Console: http://localhost:8080/h2-console
📈 Metrics: http://localhost:8080/actuator/prometheus
```

## 🔧 **Configuration Details**

### **Database Configuration**
```properties
# H2 (Development)
spring.datasource.url=jdbc:h2:file:~/cloudstorage/db
spring.datasource.driverClassName=org.h2.Driver
spring.jpa.database-platform=org.hibernate.dialect.H2Dialect

# PostgreSQL (Production)
spring.datasource.url=jdbc:postgresql://localhost:5432/filedb
spring.datasource.driver-class-name=org.postgresql.Driver
spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect

# MySQL (Alternative)
spring.datasource.url=jdbc:mysql://localhost:3306/filedb
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
spring.jpa.database-platform=org.hibernate.dialect.MySQLDialect
```

### **Application Properties**
```properties
# Server Configuration
server.port=8080
server.servlet.context-path=/

# File Upload Limits
spring.servlet.multipart.max-file-size=100MB
spring.servlet.multipart.max-request-size=100MB

# JPA Settings
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
spring.jpa.properties.hibernate.format_sql=true

# Storage Configuration
app.storage.location=${user.home}/cloudstorage/uploads
app.storage.max-size=5GB
```

### **Security Configuration**
```properties
# Session Management
server.servlet.session.timeout=30m
server.servlet.session.cookie.http-only=true
server.servlet.session.cookie.secure=true

# CORS Settings
app.cors.allowed-origins=*
app.cors.allowed-methods=GET,POST,PUT,DELETE,OPTIONS
app.cors.allowed-headers=*
```

## 📊 **API Endpoints**

### **Authentication**
```http
POST /login          - User login
POST /register       - User registration
GET  /logout         - User logout
```

### **File Management**
```http
POST /upload         - Upload file
GET  /download/{id}  - Download file
POST /delete/{id}    - Delete file
POST /share/{id}     - Generate share link
```

### **Folder Management**
```http
POST /create-folder  - Create folder
POST /delete-folder/{id} - Delete folder
```

### **Profile Management**
```http
GET  /profile        - View profile
POST /profile/update - Update profile
POST /profile/picture - Upload profile picture
```

### **Sharing**
```http
GET  /shared/{token}     - Access shared file
GET  /shared-zip/{token} - Download shared ZIP
```

## 🧪 **Testing**

### **Run All Tests**
```bash
mvn test
```

### **Run Specific Test Class**
```bash
mvn test -Dtest=FileServiceTest
```

### **Run with Coverage**
```bash
mvn clean test jacoco:report
```

### **Integration Tests**
```bash
mvn test -Dspring.profiles.active=test
```

## 📦 **Deployment**

### **Docker Deployment**
```dockerfile
# Build image
docker build -t cloud-file-storage .

# Run container
docker run -p 8080:8080 cloud-file-storage
```

### **Production Deployment**
```bash
# Build for production
mvn clean package -Pprod

# Deploy to server
scp target/spring-boot-application-1.0.0.jar user@server:/opt/app/
```

## 🔍 **Monitoring**

### **Health Checks**
```http
GET /actuator/health     - Application health
GET /actuator/info        - Application info
GET /actuator/metrics     - Custom metrics
```

### **Prometheus Metrics**
```http
GET /actuator/prometheus   - Prometheus format
```

### **Key Metrics**
- `files.uploaded.total` - Total files uploaded
- `files.upload.duration` - Upload processing time
- `users.active.total` - Active user count
- `storage.used.bytes` - Storage usage

## 🐛 **Troubleshooting**

### **Common Issues**

#### **Database Connection Issues**
```bash
# Check database is running
pg_isready -h localhost -p 5432

# Verify connection string
echo $DATABASE_URL
```

#### **Port Already in Use**
```bash
# Find process using port 8080
netstat -tulpn | grep :8080

# Kill process
kill -9 <PID>
```

#### **Memory Issues**
```bash
# Increase heap size
java -Xmx2g -jar target/spring-boot-application-1.0.0.jar
```

### **Logging Configuration**
```properties
# Enable debug logging
logging.level.comFile.File=DEBUG
logging.level.org.springframework.web=DEBUG

# Log to file
logging.file.name=logs/application.log
logging.pattern.file=%d{yyyy-MM-dd HH:mm:ss} [%thread] %-5level %logger{36} - %msg%n
```

## 🤝 **Contributing**

1. 🍴 **Fork** the repository
2. 🌿 **Create** feature branch (`git checkout -b feature/amazing-feature`)
3. 💾 **Commit** changes (`git commit -m 'Add amazing feature'`)
4. 📤 **Push** to branch (`git push origin feature/amazing-feature`)
5. 🔃 **Open** Pull Request

## 📄 **License**

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## 📞 **Support**

- 📧 **Email**: support@cloudstorage.com
- 🐛 **Issues**: [GitHub Issues](https://github.com/your-username/cloud-file-storage/issues)
- 📖 **Documentation**: [Wiki](https://github.com/your-username/cloud-file-storage/wiki)

## 🏆 **Acknowledgments**

- 🟢 **Spring Team** - Excellent framework
- 🎨 **Bootstrap** - UI inspiration
- 📊 **Prometheus** - Monitoring solution
- 🔴 **Redis** - Caching and locking
- 🐘 **H2 Database** - Development database

---

<div align="center">

### 🌟 **Star this project if you find it helpful!**

[![GitHub stars](https://img.shields.io/github/stars/your-username/cloud-file-storage?style=social)](https://github.com/your-username/cloud-file-storage)
[![GitHub forks](https://img.shields.io/github/forks/your-username/cloud-file-storage?style=social)](https://github.com/your-username/cloud-file-storage/network)
[![GitHub issues](https://img.shields.io/github/issues/your-username/cloud-file-storage)](https://github.com/your-username/cloud-file-storage/issues)

Made with ❤️ by [Your Name](https://github.com/your-username)

</div>
