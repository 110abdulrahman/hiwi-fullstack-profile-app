fetch('/api/profile')
    .then(function (response) {
        return response.json();
    })
    .then(function (data) {
        document.getElementById('name').textContent = data.name;
        document.getElementById('motivation').textContent = data.motivation;
    })
    .catch(function (error) {
        console.error('Error fetching profile:', error);
        document.getElementById('name').textContent = 'Error loading profile';
    });
