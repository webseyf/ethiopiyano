<?php

use App\Http\Controllers\Api\AttachmentController;
use App\Http\Controllers\Api\AuthController;
use App\Http\Controllers\Api\SyncController;
use App\Http\Middleware\AuthenticateApiToken;
use Illuminate\Support\Facades\Route;

Route::post('/register', [AuthController::class, 'register']);
Route::post('/login', [AuthController::class, 'login']);
Route::post('/forgot-password', [AuthController::class, 'forgotPassword']);

Route::middleware(AuthenticateApiToken::class)->group(function () {
    Route::post('/logout', [AuthController::class, 'logout']);
    Route::post('/sync', [SyncController::class, 'sync']);
    Route::post('/attachments/upload', [AttachmentController::class, 'upload']);
    Route::get('/attachments/{id}/download', [AttachmentController::class, 'download']);
});

