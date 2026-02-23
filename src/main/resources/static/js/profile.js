document.addEventListener('DOMContentLoaded', function() {
    // Show any messages from session storage
    const sessionMessage = sessionStorage.getItem('message');
    const sessionError = sessionStorage.getItem('error');
    
    if(sessionMessage) {
        showMessage(sessionMessage);
        sessionStorage.removeItem('message');
    }
    
    if(sessionError) {
        showError(sessionError);
        sessionStorage.removeItem('error');
    }
    
    // Initialize profile picture upload
    initializeProfileUpload();
    
    // Initialize form validation
    initializeFormValidation();
});

function initializeProfileUpload() {
    const fileInput = document.querySelector('input[type="file"][accept="image/*"]');
    const uploadForm = document.querySelector('form[action="/profile/picture"]');
    
    if (fileInput && uploadForm) {
        fileInput.addEventListener('change', function(e) {
            const file = e.target.files[0];
            if (file) {
                // Validate file type
                if (!file.type.startsWith('image/')) {
                    showError('Please select an image file');
                    e.target.value = '';
                    return;
                }
                
                // Validate file size (5MB max)
                const maxSize = 5 * 1024 * 1024;
                if (file.size > maxSize) {
                    showError('Image size must be less than 5MB');
                    e.target.value = '';
                    return;
                }
                
                // Preview image
                previewImage(file);
            }
        });
        
        uploadForm.addEventListener('submit', function(e) {
            const file = fileInput.files[0];
            if (!file) {
                e.preventDefault();
                showError('Please select an image file');
                return;
            }
            
            showMessage('Uploading profile picture...');
        });
    }
}

function previewImage(file) {
    const reader = new FileReader();
    reader.onload = function(e) {
        const profilePic = document.querySelector('.profile-pic');
        if (profilePic) {
            profilePic.src = e.target.result;
        }
    };
    reader.readAsDataURL(file);
}

function initializeFormValidation() {
    const editForm = document.querySelector('form[action="/profile/update"]');
    if (editForm) {
        editForm.addEventListener('submit', function(e) {
            if (!validateProfileForm()) {
                e.preventDefault();
            }
        });
    }
}

function validateProfileForm() {
    const fullName = document.querySelector('input[name="fullName"]');
    const email = document.querySelector('input[name="email"]');
    const phone = document.querySelector('input[name="phone"]');
    
    // Validate full name
    if (!fullName.value.trim()) {
        showError('Full name is required');
        fullName.focus();
        return false;
    }
    
    if (fullName.value.length < 2) {
        showError('Full name must be at least 2 characters');
        fullName.focus();
        return false;
    }
    
    // Validate email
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
    
    // Validate phone
    if (!phone.value.trim()) {
        showError('Phone number is required');
        phone.focus();
        return false;
    }
    
    if (!validatePhone(phone.value)) {
        showError('Please enter a valid phone number');
        phone.focus();
        return false;
    }
    
    return true;
}

function validateEmail(email) {
    const re = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    return re.test(email);
}

function validatePhone(phone) {
    // Basic phone validation - allows digits, spaces, dashes, parentheses
    const re = /^[\d\s\-\(\)]+$/;
    return re.test(phone) && phone.replace(/\D/g, '').length >= 10;
}

function showMessage(message) {
    const messageDiv = document.getElementById('message');
    if (messageDiv) {
        messageDiv.style.display = 'block';
        messageDiv.innerText = message;
        
        // Auto-hide after 3 seconds
        setTimeout(() => {
            messageDiv.style.display = 'none';
        }, 3000);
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

// Add keyboard shortcuts
document.addEventListener('keydown', function(e) {
    // Escape to go back to files
    if (e.key === 'Escape') {
        window.location.href = '/home';
    }
    
    // Ctrl+E to edit profile
    if (e.ctrlKey && e.key === 'e') {
        e.preventDefault();
        window.location.href = '/profile/edit';
    }
});
