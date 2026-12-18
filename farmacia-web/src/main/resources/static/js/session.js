// Gestión de sesión de usuario
(function() {
    'use strict';

    let currentUser = null;

    // Obtener usuario de la sesión (primero intenta sessionStorage, luego servidor)
    async function getCurrentUser() {
        // Si ya tenemos el usuario en memoria, devolverlo
        if (currentUser) {
            return currentUser;
        }

        // Intentar obtener de sessionStorage
        const userJson = sessionStorage.getItem('user');
        if (userJson) {
            currentUser = JSON.parse(userJson);
            return currentUser;
        }

        // Si no está en sessionStorage, verificar en el servidor
        try {
            const response = await fetch('/api/auth/me');
            const data = await response.json();

            if (data.authenticated && data.user) {
                // Guardar en sessionStorage para futuras consultas
                sessionStorage.setItem('user', JSON.stringify(data.user));
                currentUser = data.user;
                return currentUser;
            }
        } catch (error) {
            console.error('Error al verificar autenticación:', error);
        }

        // Si no hay sesión, redirigir al login (excepto si ya estamos en login/registro)
        if (!window.location.pathname.includes('/login') &&
            !window.location.pathname.includes('/registro') &&
            !window.location.pathname.includes('/')) {
            window.location.href = '/login';
        }
        return null;
    }

    // Actualizar información del usuario en el sidebar
    async function updateUserProfile() {
        const user = await getCurrentUser();
        if (!user) return;

        // Actualizar nombre
        const nameElements = document.querySelectorAll('.sidebar-profile-name');
        nameElements.forEach(el => {
            el.textContent = user.nombre || 'Usuario';
        });

        // Actualizar rol (etiqueta legible, no el código interno)
        const roleElements = document.querySelectorAll('.sidebar-profile-role');
        roleElements.forEach(el => {
            el.textContent = window.rolLabel(user.rol);
        });

        // Actualizar avatar con iniciales
        const avatarElements = document.querySelectorAll('.sidebar-avatar');
        avatarElements.forEach(el => {
            const iniciales = user.nombre
                ? user.nombre.split(' ').map(n => n[0]).join('').substring(0, 2).toUpperCase()
                : 'U';
            el.textContent = iniciales;
        });
    }

    // Muestra lo reservado a administradores y el contador de propuestas de liquidación.
    // La API valida el rol en el servidor: esto solo evita mostrar enlaces que darían 403.
    async function updateAdminUi() {
        const user = await getCurrentUser();
        if (!user || user.rol !== 'ADMINISTRADOR') return;

        document.querySelectorAll('[data-admin-only]').forEach(el => {
            el.style.display = '';
        });
        if (window.location.pathname.startsWith('/liquidaciones')) {
            document.querySelectorAll('a[href="/liquidaciones"].nav-item').forEach(el => el.classList.add('active'));
        }
        window.refreshLiquidacionesBadge();
    }

    window.refreshLiquidacionesBadge = async function() {
        try {
            const response = await fetch('/api/liquidaciones/resumen');
            if (!response.ok) return;
            const resumen = await response.json();
            document.querySelectorAll('[data-liquidaciones-badge]').forEach(el => {
                el.textContent = resumen.pendientes > 99 ? '99+' : String(resumen.pendientes);
                el.style.display = resumen.pendientes > 0 ? '' : 'none';
            });
            document.dispatchEvent(new CustomEvent('liquidaciones:resumen', { detail: resumen }));
        } catch (error) {
            console.error('Error al cargar el resumen de liquidaciones:', error);
        }
    };

    const ES = !(document.documentElement.lang || 'es').toLowerCase().startsWith('en');

    // Nombre visible de cada rol
    window.rolLabel = function(rol) {
        if (rol === 'ADMINISTRADOR') return ES ? 'Administrador' : 'Administrator';
        return ES ? 'Usuario' : 'User';
    };

    // Vuelve a leer el usuario del servidor (después de editar el perfil)
    window.refreshCurrentUser = async function() {
        sessionStorage.removeItem('user');
        currentUser = null;
        const user = await getCurrentUser();
        await updateUserProfile();
        return user;
    };

    // Aviso flotante común a todas las pantallas (mismo estilo que Liquidaciones)
    window.notify = function(message, isError) {
        let box = document.getElementById('app-toasts');
        if (!box) {
            box = document.createElement('div');
            box.id = 'app-toasts';
            box.className = 'lq-toasts';
            box.setAttribute('aria-live', 'polite');
            document.body.appendChild(box);
        }
        const el = document.createElement('div');
        el.className = 'lq-toast' + (isError ? ' error' : '');
        el.setAttribute('role', isError ? 'alert' : 'status');
        el.textContent = message;
        box.appendChild(el);
        setTimeout(() => el.remove(), isError ? 6000 : 3500);
    };

    // Menú lateral en pantallas chicas: botón hamburguesa + fondo para cerrar
    function setupMobileMenu() {
        const sidebar = document.querySelector('.sidebar');
        if (!sidebar || document.querySelector('.mobile-menu-toggle')) return;

        const toggle = document.createElement('button');
        toggle.type = 'button';
        toggle.className = 'mobile-menu-toggle';
        toggle.setAttribute('aria-label', ES ? 'Abrir menú' : 'Open menu');
        toggle.setAttribute('aria-expanded', 'false');
        toggle.innerHTML = '<svg fill="none" stroke-width="2" stroke-linecap="round" viewBox="0 0 24 24">'
            + '<line x1="3" y1="6" x2="21" y2="6"></line><line x1="3" y1="12" x2="21" y2="12"></line>'
            + '<line x1="3" y1="18" x2="21" y2="18"></line></svg>';

        const overlay = document.createElement('div');
        overlay.className = 'mobile-overlay';

        const setOpen = open => {
            sidebar.classList.toggle('mobile-open', open);
            overlay.classList.toggle('active', open);
            toggle.setAttribute('aria-expanded', String(open));
        };
        toggle.addEventListener('click', () => setOpen(!sidebar.classList.contains('mobile-open')));
        overlay.addEventListener('click', () => setOpen(false));
        document.addEventListener('keydown', e => { if (e.key === 'Escape') setOpen(false); });

        document.body.appendChild(overlay);
        document.body.appendChild(toggle);
    }

    // Botón "Cerrar sesión" junto al perfil, en la barra lateral de todas las pantallas
    function setupLogoutButton() {
        const footer = document.querySelector('.sidebar-footer');
        if (!footer || footer.querySelector('.sidebar-logout')) return;
        const label = ES ? 'Cerrar sesión' : 'Sign out';
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'sidebar-logout';
        btn.title = label;
        btn.setAttribute('aria-label', label);
        btn.innerHTML = '<svg width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" '
            + 'stroke-linecap="round" stroke-linejoin="round" viewBox="0 0 24 24">'
            + '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"></path>'
            + '<polyline points="16 17 21 12 16 7"></polyline><line x1="21" y1="12" x2="9" y2="12"></line></svg>';
        btn.addEventListener('click', () => window.logout());
        footer.classList.add('has-logout');
        footer.appendChild(btn);
    }

    // Cerrar sesión
    window.logout = function() {
        sessionStorage.removeItem('user');
        currentUser = null;
        window.location.href = '/logout';
    };

    // Ejecutar al cargar la página
    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', updateUserProfile);
        document.addEventListener('DOMContentLoaded', updateAdminUi);
        document.addEventListener('DOMContentLoaded', setupMobileMenu);
        document.addEventListener('DOMContentLoaded', setupLogoutButton);
    } else {
        setupLogoutButton();
        updateUserProfile();
        updateAdminUi();
        setupMobileMenu();
    }

    // Exponer función globalmente
    window.getCurrentUser = getCurrentUser;
})();
