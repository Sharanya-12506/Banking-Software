import { Routes } from '@angular/router';
import { roleGuard } from './core/guards';

const staff = roleGuard('BANK_OFFICER', 'ADMIN');

export const routes: Routes = [
  { path: '', loadComponent: () => import('./pages/home').then(m => m.HomePage) },
  { path: 'login', loadComponent: () => import('./pages/login').then(m => m.LoginPage) },
  { path: 'register', loadComponent: () => import('./pages/register').then(m => m.RegisterPage) },
  { path: 'forgot-password', loadComponent: () => import('./pages/forgot-password').then(m => m.ForgotPasswordPage) },

  { path: 'products', canActivate: [roleGuard('CUSTOMER', 'BANK_OFFICER', 'ADMIN')], loadComponent: () => import('./pages/products').then(m => m.ProductsPage) },
  // open to guests and every role; saving a report stays customer-only (the calculator backend enforces it)
  { path: 'calculator', loadComponent: () => import('./pages/calculator').then(m => m.CalculatorPage) },
  // public FD rate card (read-only); managing products stays on Bank products
  { path: 'rates', loadComponent: () => import('./pages/rates').then(m => m.RatesPage) },

  // customer
  { path: 'onboarding', canActivate: [roleGuard('CUSTOMER')], loadComponent: () => import('./pages/onboarding').then(m => m.OnboardingPage) },
  { path: 'profile', canActivate: [roleGuard('CUSTOMER')], loadComponent: () => import('./pages/profile').then(m => m.ProfilePage) },
  { path: 'accounts', canActivate: [roleGuard('CUSTOMER')], loadComponent: () => import('./pages/accounts').then(m => m.AccountsPage) },

  // fixed deposits (everyone signed in sees their own; the server limits what each role may do)
  { path: 'fd', canActivate: [roleGuard('CUSTOMER', 'BANK_OFFICER', 'ADMIN')], loadComponent: () => import('./pages/fd-accounts').then(m => m.FdAccountsPage) },
  // customers send a request a bank officer approves; staff open the FD straight away
  { path: 'fd/new', canActivate: [roleGuard('CUSTOMER', 'BANK_OFFICER', 'ADMIN')], loadComponent: () => import('./pages/account-new').then(m => m.AccountNewPage) },
  { path: 'fd/operations', canActivate: [staff], loadComponent: () => import('./pages/fd-operations').then(m => m.FdOperationsPage) },
  { path: 'fd/:fdaId', canActivate: [roleGuard('CUSTOMER', 'BANK_OFFICER', 'ADMIN')], loadComponent: () => import('./pages/account-detail').then(m => m.AccountDetailPage) },
  { path: 'reports', canActivate: [roleGuard('CUSTOMER', 'BANK_OFFICER', 'ADMIN')], loadComponent: () => import('./pages/reports').then(m => m.ReportsPage) },

  // bank officer + admin
  { path: 'staff/approvals', canActivate: [staff], loadComponent: () => import('./pages/staff-approvals').then(m => m.StaffApprovalsPage) },
  { path: 'staff/customers', canActivate: [staff], loadComponent: () => import('./pages/staff-customers').then(m => m.StaffCustomersPage) },
  { path: 'staff/customers/new', canActivate: [staff], loadComponent: () => import('./pages/staff-customer-new').then(m => m.StaffCustomerNewPage) },
  { path: 'staff/customers/:custId', canActivate: [staff], loadComponent: () => import('./pages/staff-customer-detail').then(m => m.StaffCustomerDetailPage) },

  // admin only
  { path: 'admin/users', canActivate: [roleGuard('ADMIN')], loadComponent: () => import('./pages/admin-users').then(m => m.AdminUsersPage) },
  { path: 'admin/classifications', canActivate: [roleGuard('ADMIN')], loadComponent: () => import('./pages/admin-classifications').then(m => m.AdminClassificationsPage) },

  { path: 'forbidden', loadComponent: () => import('./pages/forbidden').then(m => m.ForbiddenPage) },
  { path: '**', redirectTo: '' }
];
