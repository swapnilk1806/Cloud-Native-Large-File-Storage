document.addEventListener('DOMContentLoaded', function() {
    const urlParams = new URLSearchParams(window.location.search);
    
    // Show registration success message
    if(urlParams.has('registered')) {
        showMessage('Registration successful! Please login.');
    }
    
    // Show login error message
    if(urlParams.has('error')) {
        showError('Invalid username or password');
    }
    
    // Show registration error message
    if(urlParams.has('error')) {
        const errorMsg = decodeURIComponent(urlParams.get('error'));
        showError(errorMsg);
    }
});

function showMessage(message) {
    const messageDiv = document.getElementById('message');
    if (messageDiv) {
        messageDiv.style.display = 'block';
        messageDiv.innerText = message;
        
        // Auto-hide after 5 seconds
        setTimeout(() => {
            messageDiv.style.display = 'none';
        }, 5000);
    }
}

function showError(message) {
    const errorDiv = document.getElementById('error');
    if (errorDiv) {
        errorDiv.style.display = 'block';
        errorDiv.innerText = message;
        
        // Auto-hide after 5 seconds
        setTimeout(() => {
            errorDiv.style.display = 'none';
        }, 5000);
    }
}

// Form validation
function validateLoginForm() {
    const username = document.querySelector('input[name="username"]');
    const password = document.querySelector('input[name="password"]');
    
    if (!username.value.trim()) {
        showError('Username is required');
        username.focus();
        return false;
    }
    
    if (!password.value.trim()) {
        showError('Password is required');
        password.focus();
        return false;
    }
    
    return true;
}

function validateRegisterForm() {
    const username = document.querySelector('input[name="username"]');
    const fullName = document.querySelector('input[name="fullName"]');
    const email = document.querySelector('input[name="email"]');
    const phone = document.querySelector('input[name="phone"]');
    const password = document.querySelector('input[name="password"]');
    
    if (!username.value.trim()) {
        showError('Username is required');
        username.focus();
        return false;
    }
    
    if (username.value.length < 3) {
        showError('Username must be at least 3 characters');
        username.focus();
        return false;
    }
    
    if (!fullName.value.trim()) {
        showError('Full name is required');
        fullName.focus();
        return false;
    }
    
    if (!email.value.trim()) {
        showError('Email is required');
        email.focus();
        return false;
    }
    
    if (!validateEmail(email.value)) {
        showError('Please enter a valid email address');
        email.focus();
        return false;
    }
    
    if (!phone.value.trim()) {
        showError('Phone number is required');
        phone.focus();
        return false;
    }
    
    if (!password.value.trim()) {
        showError('Password is required');
        password.focus();
        return false;
    }
    
    if (password.value.length < 6) {
        showError('Password must be at least 6 characters');
        password.focus();
        return false;
    }
    
    return true;
}

function validateEmail(email) {
    const re = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    return re.test(email);
}

// Add form validation listeners
document.addEventListener('DOMContentLoaded', function() {
    const loginForm = document.querySelector('form[action="/login"]');
    if (loginForm) {
        loginForm.addEventListener('submit', function(e) {
            if (!validateLoginForm()) {
                e.preventDefault();
            }
        });
    }
    
    const registerForm = document.querySelector('form[action="/register"]');
    if (registerForm) {
        registerForm.addEventListener('submit', function(e) {
            if (!validateRegisterForm()) {
                e.preventDefault();
            }
        });
    }
});
