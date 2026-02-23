let refreshInterval;

document.addEventListener('DOMContentLoaded', function() {
    const autoRefresh = document.getElementById('autoRefresh');
    if(autoRefresh) {
        autoRefresh.addEventListener('change', function(e) {
            if(e.target.checked) {
                refreshInterval = setInterval(() => location.reload(), 5000);
            } else {
                clearInterval(refreshInterval);
            }
        });
        
        // Start auto-refresh if checked
        if(autoRefresh.checked) {
            refreshInterval = setInterval(() => location.reload(), 5000);
        }
    }
    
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
});

async function shareFile(id) {
    try {
        const resp = await fetch('/share/' + id, {method:'POST'});
        if(resp.ok) {
            const token = await resp.text();
            const shareLink = window.location.origin + '/shared/' + token;
            document.getElementById('shareLink').value = shareLink;
            document.getElementById('shareLinkContainer').style.display = 'block';
            
            // Copy to clipboard
            navigator.clipboard.writeText(shareLink).then(() => {
                showMessage('Share link copied to clipboard!');
            });
        } else {
            showError('Failed to generate share link');
        }
    } catch (error) {
        showError('Error generating share link: ' + error.message);
    }
}

async function shareSelected() {
    const checkboxes = document.querySelectorAll('.file-checkbox:checked');
    const ids = Array.from(checkboxes).map(cb => cb.value);
    
    if(ids.length === 0) {
        showError('Please select files to share');
        return;
    }
    
    try {
        const resp = await fetch('/share-multiple', {
            method:'POST', 
            headers:{'Content-Type':'application/json'}, 
            body:JSON.stringify(ids)
        });
        
        if(resp.ok) {
            const token = await resp.text();
            const shareLink = window.location.origin + '/shared-zip/' + token;
            document.getElementById('shareLink').value = shareLink;
            document.getElementById('shareLinkContainer').style.display = 'block';
            
            // Copy to clipboard
            navigator.clipboard.writeText(shareLink).then(() => {
                showMessage('Share link copied to clipboard!');
            });
        } else {
            showError('Failed to generate share link');
        }
    } catch (error) {
        showError('Error generating share link: ' + error.message);
    }
}

async function deleteFile(id) {
    if(!confirm('Are you sure you want to delete this file?')) {
        return;
    }
    
    try {
        const resp = await fetch('/delete/' + id, {method:'POST'});
        if(resp.ok) {
            showMessage('File deleted successfully');
            setTimeout(() => location.reload(), 1000);
        } else {
            const errorText = await resp.text();
            showError('Failed to delete file: ' + errorText);
        }
    } catch (error) {
        showError('Error deleting file: ' + error.message);
    }
}

async function deleteFolder(id) {
    if(!confirm('Are you sure you want to delete this folder and all its contents?')) {
        return;
    }
    
    try {
        const resp = await fetch('/delete-folder/' + id, {method:'POST'});
        if(resp.ok) {
            showMessage('Folder deleted successfully');
            setTimeout(() => location.reload(), 1000);
        } else {
            const errorText = await resp.text();
            showError('Failed to delete folder: ' + errorText);
        }
    } catch (error) {
        showError('Error deleting folder: ' + error.message);
    }
}

function selectAll() {
    document.querySelectorAll('.file-checkbox').forEach(cb => cb.checked = true);
    updateShareButton();
}

function deselectAll() {
    document.querySelectorAll('.file-checkbox').forEach(cb => cb.checked = false);
    updateShareButton();
}

function updateShareButton() {
    const selectedCount = document.querySelectorAll('.file-checkbox:checked').length;
    const shareButton = document.querySelector('button[onclick="shareSelected()"]');
    
    if (shareButton) {
        if (selectedCount > 0) {
            shareButton.textContent = `Share Selected (${selectedCount})`;
            shareButton.disabled = false;
        } else {
            shareButton.textContent = 'Share Selected';
            shareButton.disabled = true;
        }
    }
}

// Update share button when checkboxes change
document.addEventListener('DOMContentLoaded', function() {
    const checkboxes = document.querySelectorAll('.file-checkbox');
    checkboxes.forEach(checkbox => {
        checkbox.addEventListener('change', updateShareButton);
    });
    
    // Initial update
    updateShareButton();
});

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

// File upload progress
function handleFileUpload() {
    const fileInput = document.getElementById('file');
    const uploadForm = document.querySelector('.upload-form');
    
    if (fileInput && uploadForm) {
        uploadForm.addEventListener('submit', function(e) {
            const file = fileInput.files[0];
            if (file) {
                const fileSize = file.size;
                const maxSize = 100 * 1024 * 1024; // 100MB
                
                if (fileSize > maxSize) {
                    e.preventDefault();
                    showError('File size exceeds 100MB limit');
                    return;
                }
                
                // Show upload progress
                showMessage('Uploading file... Please wait.');
            }
        });
    }
}

// Initialize upload handler
document.addEventListener('DOMContentLoaded', handleFileUpload);

// Keyboard shortcuts
document.addEventListener('keydown', function(e) {
    // Ctrl+A to select all files
    if (e.ctrlKey && e.key === 'a') {
        e.preventDefault();
        selectAll();
    }
    
    // Escape to deselect all
    if (e.key === 'Escape') {
        deselectAll();
    }
    
    // F5 to refresh
    if (e.key === 'F5') {
        e.preventDefault();
        location.reload();
    }
});
