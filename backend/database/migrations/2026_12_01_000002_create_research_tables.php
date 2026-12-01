<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::create('folders', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->uuid('parent_id')->nullable()->index();
            $table->string('name');
            $table->integer('sort_order')->default(0);
            $table->bigInteger('created_at_ms');
            $table->bigInteger('updated_at_ms')->index();
            $table->bigInteger('deleted_at_ms')->nullable();
            $table->timestamps();

            $table->index(['user_id', 'updated_at_ms']);
        });

        Schema::create('documents', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->uuid('folder_id')->nullable()->index();
            $table->string('title')->default('');
            $table->longText('content_json');
            $table->longText('plain_text');
            $table->string('document_type', 32)->default('RESEARCH')->index();
            $table->string('question_category')->nullable();
            $table->boolean('is_favorite')->default(false)->index();
            $table->bigInteger('last_opened_at_ms')->nullable();
            $table->bigInteger('created_at_ms');
            $table->bigInteger('updated_at_ms')->index();
            $table->bigInteger('deleted_at_ms')->nullable();
            $table->timestamps();

            $table->index(['user_id', 'updated_at_ms']);
        });

        Schema::create('tags', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('name');
            $table->bigInteger('created_at_ms');
            $table->bigInteger('updated_at_ms')->index();
            $table->bigInteger('deleted_at_ms')->nullable();
            $table->timestamps();

            $table->index(['user_id', 'updated_at_ms']);
        });

        Schema::create('document_tags', function (Blueprint $table) {
            $table->uuid('document_id');
            $table->uuid('tag_id');
            $table->primary(['document_id', 'tag_id']);
        });

        Schema::create('attachments', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->uuid('document_id')->nullable()->index();
            $table->uuid('inbox_item_id')->nullable()->index();
            $table->string('file_name');
            $table->string('mime_type');
            $table->bigInteger('file_size')->default(0);
            $table->string('remote_path')->nullable();
            $table->boolean('is_inline_image')->default(false);
            $table->string('caption')->nullable();
            $table->bigInteger('created_at_ms');
            $table->bigInteger('updated_at_ms')->index();
            $table->bigInteger('deleted_at_ms')->nullable();
            $table->timestamps();

            $table->index(['user_id', 'updated_at_ms']);
        });

        Schema::create('inbox_items', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('title');
            $table->longText('content');
            $table->uuid('converted_document_id')->nullable();
            $table->bigInteger('created_at_ms');
            $table->bigInteger('updated_at_ms')->index();
            $table->bigInteger('deleted_at_ms')->nullable();
            $table->timestamps();

            $table->index(['user_id', 'updated_at_ms']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('inbox_items');
        Schema::dropIfExists('attachments');
        Schema::dropIfExists('document_tags');
        Schema::dropIfExists('tags');
        Schema::dropIfExists('documents');
        Schema::dropIfExists('folders');
    }
};

